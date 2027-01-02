import {
  ActionIcon,
  Anchor,
  Badge,
  Button,
  Card,
  Group,
  Menu,
  Modal,
  Popover,
  Select,
  SimpleGrid,
  Stack,
  Text,
  TextInput,
  Title,
  Tooltip,
} from '@mantine/core'
import { notifications } from '@mantine/notifications'
import { useMutation, useMutationState, useQueryClient } from '@tanstack/react-query'
import { useState, type DragEvent, type FormEvent } from 'react'
import { ApiError } from '../../api/errors'
import {
  addTask,
  changeTaskStatus,
  deleteTask,
  editTask,
  workspaceKeys,
  type Task,
  type TaskStatus,
  type Workspace,
  type WorkspaceMember,
} from '../../api/workspaces'
import { ROLE_LABELS } from '../../constants/labels'

const TITLE_MAX = 50

/**
 * 드래그할 때 실어 보내는 데이터의 종류 이름. 'text/plain' 대신 우리만 쓰는 이름을 써서,
 * 놓는 쪽(열)이 "할 일 카드를 끌고 왔을 때"만 반응하게 한다 (파일·글자를 끌 때는 무시)
 */
const TASK_DRAG_TYPE = 'application/x-commitmate-task'

/** 보드 열 순서와 이름 */
const COLUMNS: { status: TaskStatus; label: string; color: string }[] = [
  {status: 'TODO', label: '할 일', color: 'gray'},
  {status: 'IN_PROGRESS', label: '진행 중', color: 'blue'},
  {status: 'DONE', label: '완료', color: 'teal'},
]

/** "2026-12-20" → "12/20" */
const monthDay = (date: string) => `${Number(date.slice(5, 7))}/${Number(date.slice(8, 10))}`

/** 담당자 고르기 칸에 보일 이름: "김민준 · 백엔드 (팀장)" (#131 리뷰) */
const memberLabel = (m: WorkspaceMember) => `${m.name} · ${ROLE_LABELS[m.role]}${m.leader ? ' (팀장)' : ''}`

/** 마감일이 빠른 것부터, 마감일 없는 건 맨 뒤 (같으면 만든 순) */
function byDueDate(a: Task, b: Task) {
  if (a.dueDate === b.dueDate) return a.id - b.id
  if (a.dueDate === null) return 1
  if (b.dueDate === null) return -1
  return a.dueDate < b.dueDate ? -1 : 1
}

/** 마감일 배지: 완료가 아닌데 지났으면 빨강, 오늘이면 주황 */
function DueBadge({dueDate, done, today}: { dueDate: string; done: boolean; today: string }) {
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

/**
 * 할 일 추가·수정 모달. task를 주면 그 값으로 채워서 수정, 없으면 새로 추가.
 * 열 때마다 새로 만들어서(부모가 `&&`로 그림) 입력칸이 항상 지금 값으로 시작한다
 */
function TaskFormModal({
                         projectId,
                         members,
                         task,
                         onClose,
                       }: {
  projectId: number
  members: WorkspaceMember[]
  task?: Task
  onClose: () => void
}) {
  const queryClient = useQueryClient()
  const [title, setTitle] = useState(task?.title ?? '')
  const [assignee, setAssignee] = useState<string | null>(task?.assigneeId != null ? String(task.assigneeId) : null)
  const [dueDate, setDueDate] = useState(task?.dueDate ?? '')
  const [touched, setTouched] = useState(false)
  // 창을 연 순간의 version을 붙잡아 둔다. 목록이 새로 불러와져도 이 값은 그대로라, 그사이 남이 고쳤으면 서버가 409로 막는다
  const [baseVersion] = useState(task?.version)

  const save = useMutation({
    mutationFn: () => {
      const input = {
        title: title.trim(),
        assigneeId: assignee === null ? null : Number(assignee),
        dueDate: dueDate || null, // 날짜 칸이 비어 있으면 ''라서 null로 바꿔 보낸다
      }
      return task ? editTask(projectId, task.id, {...input, version: baseVersion ?? 0}) : addTask(projectId, input)
    },
    onSuccess: (saved) => {
      notifications.show({
        color: 'teal',
        message: task ? `"${saved.title}" 할 일을 고쳤어요` : `"${saved.title}" 할 일을 추가했어요`,
      })
      onClose()
    },
    // 409 COLLAB_013(다른 팀원이 먼저 고침): 안내 토스트는 공통 처리가 띄운다. 창을 닫아 새로 불러온 내용을 보게 한다
    onError: (error) => {
      if (error instanceof ApiError && error.code === 'COLLAB_013') onClose()
    },
    onSettled: () => queryClient.invalidateQueries({queryKey: workspaceKeys.detail(projectId)}),
  })

  function submit(event: FormEvent) {
    event.preventDefault()
    setTouched(true)
    if (!title.trim()) return
    save.mutate()
  }

  return (
    <Modal opened onClose={onClose} title={task ? '할 일 수정' : '할 일 추가'} centered>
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
            data={members.map((m) => ({value: String(m.userId), label: memberLabel(m)}))}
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
            <Button variant="default" onClick={onClose} disabled={save.isPending}>
              닫기
            </Button>
            <Button type="submit" loading={save.isPending}>
              {task ? '저장' : '추가'}
            </Button>
          </Group>
        </Stack>
      </form>
    </Modal>
  )
}

/**
 * 할 일 카드 하나: 제목(누르면 수정), 담당자, 마감일, 삭제(한 번 물어봄).
 * 다른 열로 옮길 때는 카드를 잡아서 끈다. 어떤 할 일인지(id)를 실어 보내고, 놓는 쪽(열)이 받아서 옮긴다
 */
function TaskCard({
                    task,
                    projectId,
                    members,
                    today,
                    moving,
                    onMove,
                  }: {
  task: Task
  projectId: number
  members: WorkspaceMember[]
  today: string
  /** 이 카드를 옮기는 요청이 아직 안 끝났으면 true */
  moving: boolean
  /** 드롭다운에서 다른 상태를 골랐을 때 */
  onMove: (status: TaskStatus) => void
}) {
  const queryClient = useQueryClient()
  const [editing, setEditing] = useState(false)
  const [confirmingDelete, setConfirmingDelete] = useState(false)
  const [dragging, setDragging] = useState(false)
  const done = task.status === 'DONE'
  // 담당자가 팀을 나갔으면 members에 없다
  const assigneeName =
    task.assigneeId === null ? '담당 없음' : (members.find((m) => m.userId === task.assigneeId)?.name ?? '떠난 팀원')

  const remove = useMutation({
    mutationFn: () => deleteTask(projectId, task.id),
    onSuccess: () => notifications.show({color: 'gray', message: `"${task.title}" 할 일을 지웠어요`}),
    onSettled: () => queryClient.invalidateQueries({queryKey: workspaceKeys.detail(projectId)}),
  })
  const busy = moving || remove.isPending
  const current = COLUMNS.find((column) => column.status === task.status)

  /** 카드를 잡기 시작할 때: 어떤 할 일인지(id)를 실어 보내고, 잡은 카드를 흐리게 한다 */
  function startDrag(event: DragEvent<HTMLDivElement>) {
    // 모달·팝오버는 화면에선 카드 밖에 그려져도 React 이벤트는 카드까지 올라온다. 카드 자체를 잡았을 때만 처리한다
    if (event.target !== event.currentTarget) return
    event.dataTransfer.setData(TASK_DRAG_TYPE, String(task.id))
    event.dataTransfer.effectAllowed = 'move'
    setDragging(true)
  }

  return (
    <Card
      withBorder
      radius="sm"
      padding="sm"
      // 옮기거나 지우는 중에는 잡지 못하게 한다 (같은 카드의 요청이 겹치면 최종 상태가 틀릴 수 있다)
      draggable={!busy}
      onDragStart={startDrag}
      onDragEnd={() => setDragging(false)}
      style={{cursor: busy ? undefined : 'grab', opacity: dragging ? 0.4 : 1}}
    >
      <Stack gap={6}>
        <Group justify="space-between" wrap="nowrap" align="flex-start">
          {/* 제목을 누르면 수정. 마우스를 올리면 밑줄이 생겨서 누를 수 있다는 걸 알 수 있다 (#131 리뷰) */}
          <Tooltip label="눌러서 고치기" openDelay={300}>
            <Anchor
              component="button"
              type="button"
              underline="hover"
              size="sm"
              fw={600}
              ta="left"
              c={done ? 'dimmed' : 'var(--mantine-color-text)'}
              td={done ? 'line-through' : undefined}
              style={{wordBreak: 'break-all'}}
              aria-label={`${task.title} 고치기`}
              disabled={busy}
              onClick={() => setEditing(true)}
            >
              {task.title}
            </Anchor>
          </Tooltip>

          {/* 팀원 누구나 남의 할 일도 지울 수 있어서, 실수로 누르지 않게 한 번 묻는다 (#131 리뷰) */}
          <Popover opened={confirmingDelete} onChange={setConfirmingDelete} position="bottom-end" withArrow shadow="md">
            <Popover.Target>
              <ActionIcon
                variant="subtle"
                color="gray"
                size="sm"
                aria-label={`${task.title} 삭제`}
                disabled={busy}
                onClick={() => setConfirmingDelete((opened) => !opened)}
              >
                ✕
              </ActionIcon>
            </Popover.Target>
            <Popover.Dropdown>
              <Stack gap="xs">
                <Text size="sm">
                  이 할 일을 지울까요?
                  <br/>
                  지우면 되돌릴 수 없어요.
                </Text>
                <Group gap="xs" justify="flex-end">
                  <Button size="compact-xs" variant="default" onClick={() => setConfirmingDelete(false)}>
                    취소
                  </Button>
                  <Button size="compact-xs" color="red" loading={remove.isPending} onClick={() => remove.mutate()}>
                    지우기
                  </Button>
                </Group>
              </Stack>
            </Popover.Dropdown>
          </Popover>
        </Group>
        <Group gap={6}>
          <Badge size="sm" variant="outline" color="gray" tt="none">
            {assigneeName}
          </Badge>
          {task.dueDate && <DueBadge dueDate={task.dueDate} done={done} today={today}/>}
        </Group>
        {/* 드래그가 어렵거나 키보드만 쓰는 사람도 옮길 수 있게 한다 (#148 리뷰) */}
        <Menu position="bottom-start" shadow="md">
          <Menu.Target>
            <Button
              size="compact-xs"
              variant="light"
              color={current?.color}
              disabled={busy}
              style={{alignSelf: 'flex-start'}}
              aria-label={`${task.title} 상태 바꾸기, 지금 ${current?.label}`}
            >
              {current?.label} ▾
            </Button>
          </Menu.Target>
          <Menu.Dropdown>
            <Menu.Label>어디로 옮길까요?</Menu.Label>
            <Menu.Divider />
            {COLUMNS.filter((column) => column.status !== task.status).map((column) => (
              <Menu.Item key={column.status} onClick={() => onMove(column.status)}>
                {/* 열 제목의 숫자 배지와 같은 색을 써서 어느 열인지 바로 보이게 한다 */}
                <Badge color={column.color} variant="light" tt="none" style={{ cursor: 'pointer' }}>
                  {column.label}
                </Badge>
              </Menu.Item>
            ))}
          </Menu.Dropdown>
        </Menu>
      </Stack>

      {editing && (
        <TaskFormModal projectId={projectId} members={members} task={task} onClose={() => setEditing(false)}/>
      )}
    </Card>
  )
}

/**
 * 협업 공간 "할 일" 탭 (F9): 할 일 / 진행 중 / 완료 3열 보드. 팀원 누구나 만들고, 고치고, 옮기고, 지운다.
 * 카드를 다른 열에 끌어다 놓으면 그 상태로 바뀐다
 */
export function TasksTab({workspace}: { workspace: Workspace }) {
  const queryClient = useQueryClient()
  const [adding, setAdding] = useState(false)
  // 지금 카드를 끌고 와서 올려 둔 열. 그 열만 테두리를 강조한다
  const [overColumn, setOverColumn] = useState<TaskStatus | null>(null)
  const {project, members, tasks, attendance} = workspace
  const boardKey = workspaceKeys.detail(project.id)
  // 드래그 요청에 붙이는 이름표. 지금 몇 개가 도는지 셀 때 쓴다 (onSettled)
  const dropKey = [...boardKey, 'task-drop']

  /** 화면(캐시)에서 이 할 일의 상태만 바꾼다. 다른 카드는 건드리지 않는다 */
  function updateCardStatus(taskId: number, status: TaskStatus) {
    queryClient.setQueryData<Workspace>(boardKey, (old) =>
      old ? {...old, tasks: old.tasks.map((t) => (t.id === taskId ? {...t, status} : t))} : old,
    )
  }

  /**
   * 드래그로 옮기기 (낙관적 업데이트): 서버 응답을 기다리지 않고 화면부터 옮기고, 실패하면 되돌린다.
   * 응답을 기다리면 그동안 카드가 원래 열에 남아 있다가 나중에 옮겨져서 튀어 보인다
   */
  const drop = useMutation({
    mutationKey: dropKey,
    mutationFn: ({taskId, status}: { taskId: number; status: TaskStatus }) =>
      changeTaskStatus(project.id, taskId, status),
    onMutate: async ({taskId, status}) => {
      // 30초마다 도는 자동 새로고침이 날아가는 중이면 멈춘다. 옮기기 전 값이 늦게 도착해 방금 옮긴 카드를 되돌리지 않게
      await queryClient.cancelQueries({queryKey: boardKey})
      const board = queryClient.getQueryData<Workspace>(boardKey)
      const previousStatus = board?.tasks.find((t) => t.id === taskId)?.status
      updateCardStatus(taskId, status)
      return {previousStatus}
    },
    // 실패한 카드만 원래 열로 되돌린다. 보드 전체를 되돌리면 그사이 옮긴 다른 카드까지 돌아간다.
    // 에러 문구는 공통 에러 토스트가 서버 문구로 보여 준다
    onError: (_error, {taskId}, result) => {
      if (result?.previousStatus) updateCardStatus(taskId, result.previousStatus)
    },
    // 서버 값으로 다시 맞춘다. 여러 장을 빠르게 옮겼으면 마지막 요청이 끝날 때 한 번만 (중간에 불러오면 아직 저장 안 된 카드가 잠깐 되돌아감)
    onSettled: async () => {
      if (queryClient.isMutating({mutationKey: dropKey}) === 1) {
        await queryClient.invalidateQueries({queryKey: boardKey})
      }
    },
  })

  // 이동 요청이 아직 안 끝난 할 일 id들. 보드 전체가 아니라 이 카드들만 잠근다
  const movingIds = useMutationState({
    filters: {mutationKey: dropKey, status: 'pending'},
    select: (mutation) => (mutation.state.variables as { taskId: number }).taskId,
  })

  /** 열 위로 끌고 왔을 때: 할 일 카드면 "놓을 수 있음"으로 바꾸고 그 열을 강조한다 */
  function dragOver(event: DragEvent<HTMLDivElement>, status: TaskStatus) {
    if (!event.dataTransfer.types.includes(TASK_DRAG_TYPE)) return
    event.preventDefault() // 이게 있어야 브라우저가 여기에 놓는 걸 허락한다 (기본은 "놓을 수 없음")
    event.dataTransfer.dropEffect = 'move'
    setOverColumn(status)
  }

  /** 열 밖으로 나갔을 때만 강조를 끈다. 열 안의 카드 위로 들어갈 때도 dragleave가 생겨서 깜빡이지 않게 거른다 */
  function dragLeave(event: DragEvent<HTMLDivElement>) {
    if (event.currentTarget.contains(event.relatedTarget as Node | null)) return
    setOverColumn(null)
  }

  /** 할 일을 다른 상태로 옮긴다. 이미 그 상태면 아무것도 안 하고, 오프라인이면 안내만 한다 */
  function moveTask(taskId: number, status: TaskStatus) {
    const task = tasks.find((t) => t.id === taskId)
    if (!task || task.status === status) return
    // 오프라인이면 요청이 대기 상태로 남아서, 저장 안 된 카드가 옮겨진 것처럼 보일 수 있다
    if (!navigator.onLine) {
      notifications.show({
        id: 'task-offline',
        color: 'yellow',
        title: '인터넷이 끊겨 있어요',
        message: '다시 연결된 뒤에 옮겨 주세요.',
      })
      return
    }
    drop.mutate({taskId, status})
  }

  /** 열에 놓았을 때: 실어 온 id의 할 일을 이 열의 상태로 바꾼다. 같은 열이면 요청하지 않는다 */
  function dropOn(event: DragEvent<HTMLDivElement>, status: TaskStatus) {
    event.preventDefault()
    setOverColumn(null)
    moveTask(Number(event.dataTransfer.getData(TASK_DRAG_TYPE)), status)
  }

  return (
    <Stack gap="md">
      <Group justify="space-between">
        <Text size="sm" c="dimmed">
          팀원 누구나 할 일을 만들고 드래그하거나 상태 버튼을 눌러 옮길 수 있어요. 제목을 누르면 고칠 수 있고, 마감일이 있으면 달력에도 보여요.
        </Text>
        <Button onClick={() => setAdding(true)}>+ 할 일</Button>
      </Group>

      <SimpleGrid cols={3} spacing="md">
        {COLUMNS.map((column) => {
          const items = tasks.filter((task) => task.status === column.status).sort(byDueDate)
          const over = overColumn === column.status
          return (
            <Card
              key={column.status}
              withBorder
              radius="md"
              padding="md"
              bg={over ? 'blue.0' : 'gray.0'}
              style={{borderColor: over ? 'var(--mantine-color-blue-5)' : undefined}}
              onDragOver={(event) => dragOver(event, column.status)}
              onDragLeave={dragLeave}
              onDrop={(event) => dropOn(event, column.status)}
            >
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
                      moving={movingIds.includes(task.id)}
                      onMove={(status) => moveTask(task.id, status)}
                    />
                  ))
                )}
              </Stack>
            </Card>
          )
        })}
      </SimpleGrid>

      {adding && <TaskFormModal projectId={project.id} members={members} onClose={() => setAdding(false)}/>}
    </Stack>
  )
}