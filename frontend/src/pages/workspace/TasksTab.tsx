import { ActionIcon, Badge, Button, Card, Group, Modal, Select, SimpleGrid, Stack, Text, TextInput, Title } from '@mantine/core'
import { useDisclosure } from '@mantine/hooks'
import { notifications } from '@mantine/notifications'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import {
  addTask,
  changeTaskStatus,
  deleteTask,
  workspaceKeys,
  type Task,
  type TaskStatus,
  type Workspace,
  type WorkspaceMember,
} from '../../api/workspaces'

const TITLE_MAX = 50

/** 보드 열 순서와 이름. 카드의 ← → 버튼은 이 순서대로 옮긴다 */
const COLUMNS: { status: TaskStatus; label: string; color: string }[] = [
  { status: 'TODO', label: '할 일', color: 'gray' },
  { status: 'IN_PROGRESS', label: '진행 중', color: 'blue' },
  { status: 'DONE', label: '완료', color: 'teal' },
]

/** "2026-12-20" → "12/20" */
const monthDay = (date: string) => `${Number(date.slice(5, 7))}/${Number(date.slice(8, 10))}`

/** 마감일이 빠른 것부터, 마감일 없는 건 맨 뒤 (같으면 만든 순) */
function byDueDate(a: Task, b: Task) {
  if (a.dueDate === b.dueDate) return a.id - b.id
  if (a.dueDate === null) return 1
  if (b.dueDate === null) return -1
  return a.dueDate < b.dueDate ? -1 : 1
}

/** 마감일 배지: 완료가 아닌데 지났으면 빨강, 오늘이면 주황 */
function DueBadge({ dueDate, done, today }: { dueDate: string; done: boolean; today: string }) {
  if (!done && dueDate < today) {
    return (
      <Badge size="sm" color="red" variant="light" tt="none">
        {monthDay(dueDate)} 마감 지남
      </Badge>
    )
  }
  if (!done && dueDate === today) {
    return (
      <Badge size="sm" color="orange" variant="light" tt="none">
        오늘 마감
      </Badge>
    )
  }
  return (
    <Badge size="sm" color="gray" variant="light" tt="none">
      ~{monthDay(dueDate)}
    </Badge>
  )
}

/** 할 일 카드 하나: 제목, 담당자, 마감일, 앞뒤 열로 옮기기, 삭제 */
function TaskCard({
                    task,
                    projectId,
                    members,
                    today,
                  }: {
  task: Task
  projectId: number
  members: WorkspaceMember[]
  today: string
}) {
  const queryClient = useQueryClient()
  const refresh = () => queryClient.invalidateQueries({ queryKey: workspaceKeys.detail(projectId) })
  const index = COLUMNS.findIndex((column) => column.status === task.status)
  const prev = COLUMNS[index - 1]
  const next = COLUMNS[index + 1]
  const done = task.status === 'DONE'
  // 담당자가 팀을 나갔으면 members에 없다
  const assigneeName =
    task.assigneeId === null ? '담당 없음' : (members.find((m) => m.userId === task.assigneeId)?.name ?? '떠난 팀원')

  const move = useMutation({
    mutationFn: (status: TaskStatus) => changeTaskStatus(projectId, task.id, status),
    onSettled: refresh,
  })
  const remove = useMutation({
    mutationFn: () => deleteTask(projectId, task.id),
    onSuccess: () => notifications.show({ color: 'gray', message: `"${task.title}" 할 일을 지웠어요` }),
    onSettled: refresh,
  })
  const busy = move.isPending || remove.isPending

  return (
    <Card withBorder radius="sm" padding="sm">
      <Stack gap={6}>
        <Group justify="space-between" wrap="nowrap" align="flex-start">
          <Text
            size="sm"
            fw={600}
            td={done ? 'line-through' : undefined}
            c={done ? 'dimmed' : undefined}
            style={{ wordBreak: 'break-all' }}
          >
            {task.title}
          </Text>
          <ActionIcon
            variant="subtle"
            color="gray"
            size="sm"
            aria-label={`${task.title} 삭제`}
            disabled={busy}
            onClick={() => remove.mutate()}
          >
            ✕
          </ActionIcon>
        </Group>
        <Group gap={6}>
          <Badge size="sm" variant="outline" color="gray" tt="none">
            {assigneeName}
          </Badge>
          {task.dueDate && <DueBadge dueDate={task.dueDate} done={done} today={today} />}
        </Group>
        <Group gap={6} justify="flex-end">
          {prev && (
            <Button size="compact-xs" variant="default" disabled={busy} onClick={() => move.mutate(prev.status)}>
              ← {prev.label}
            </Button>
          )}
          {next && (
            <Button
              size="compact-xs"
              variant="light"
              color={next.color}
              disabled={busy}
              onClick={() => move.mutate(next.status)}
            >
              {next.label} →
            </Button>
          )}
        </Group>
      </Stack>
    </Card>
  )
}

/** 할 일 추가: 제목은 꼭, 담당자·마감일은 없어도 된다. 새 할 일은 "할 일" 열에 들어간다 */
function AddTaskModal({
                        projectId,
                        members,
                        opened,
                        onClose,
                      }: {
  projectId: number
  members: WorkspaceMember[]
  opened: boolean
  onClose: () => void
}) {
  const queryClient = useQueryClient()
  const [title, setTitle] = useState('')
  const [assignee, setAssignee] = useState<string | null>(null)
  const [dueDate, setDueDate] = useState('')
  const [touched, setTouched] = useState(false)

  const add = useMutation({
    mutationFn: () =>
      addTask(projectId, {
        title: title.trim(),
        assigneeId: assignee === null ? null : Number(assignee),
        dueDate: dueDate || null, // 날짜 칸이 비어 있으면 ''라서 null로 바꿔 보낸다
      }),
    onSuccess: (task) => {
      notifications.show({ color: 'teal', message: `"${task.title}" 할 일을 추가했어요` })
      close()
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: workspaceKeys.detail(projectId) }),
  })

  function close() {
    setTitle('')
    setAssignee(null)
    setDueDate('')
    setTouched(false)
    onClose()
  }

  function submit(event: FormEvent) {
    event.preventDefault()
    setTouched(true)
    if (!title.trim()) return
    add.mutate()
  }

  return (
    <Modal opened={opened} onClose={close} title="할 일 추가" centered>
      <form onSubmit={submit}>
        <Stack gap="md">
          <TextInput
            label="할 일"
            placeholder="예: 로그인 API 만들기"
            value={title}
            maxLength={TITLE_MAX}
            error={touched && !title.trim() ? '할 일을 적어 주세요' : null}
            data-autofocus
            onChange={(event) => setTitle(event.currentTarget.value)}
          />
          <Select
            label="담당자"
            placeholder="담당 없음"
            data={members.map((m) => ({ value: String(m.userId), label: m.name }))}
            value={assignee}
            clearable
            onChange={setAssignee}
          />
          <TextInput
            label="마감일"
            description="없어도 돼요. 있으면 달력에도 보여요"
            type="date"
            value={dueDate}
            onChange={(event) => setDueDate(event.currentTarget.value)}
          />
          <Group justify="flex-end">
            <Button variant="default" onClick={close} disabled={add.isPending}>
              닫기
            </Button>
            <Button type="submit" loading={add.isPending}>
              추가
            </Button>
          </Group>
        </Stack>
      </form>
    </Modal>
  )
}

/** 협업 공간 "할 일" 탭 (F9): 할 일 / 진행 중 / 완료 3열 보드. 팀원 누구나 만들고, 옮기고, 지운다 */
export function TasksTab({ workspace }: { workspace: Workspace }) {
  const [opened, { open, close }] = useDisclosure(false)
  const { project, members, tasks, attendance } = workspace

  return (
    <Stack gap="md">
      <Group justify="space-between">
        <Text size="sm" c="dimmed">
          팀원 누구나 할 일을 만들고 옮길 수 있어요. 마감일이 있으면 달력에도 보여요.
        </Text>
        <Button onClick={open}>+ 할 일</Button>
      </Group>

      <SimpleGrid cols={3} spacing="md">
        {COLUMNS.map((column) => {
          const items = tasks.filter((task) => task.status === column.status).sort(byDueDate)
          return (
            <Card key={column.status} withBorder radius="md" padding="md" bg="gray.0">
              <Stack gap="sm">
                <Group gap={6}>
                  <Title order={5}>{column.label}</Title>
                  <Badge size="sm" variant="light" color={column.color} circle>
                    {items.length}
                  </Badge>
                </Group>
                {items.length === 0 ? (
                  <Text size="sm" c="dimmed">
                    없어요
                  </Text>
                ) : (
                  items.map((task) => (
                    <TaskCard
                      key={task.id}
                      task={task}
                      projectId={project.id}
                      members={members}
                      today={attendance.today}
                    />
                  ))
                )}
              </Stack>
            </Card>
          )
        })}
      </SimpleGrid>

      <AddTaskModal projectId={project.id} members={members} opened={opened} onClose={close} />
    </Stack>
  )
}