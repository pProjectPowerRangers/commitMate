import {
  ActionIcon,
  Badge,
  Box,
  Button,
  Card,
  Group,
  Popover,
  SimpleGrid,
  Stack,
  Text,
  Title,
  UnstyledButton,
} from '@mantine/core'
import { useState, type ReactNode } from 'react'
import type { Task, TaskStatus, Workspace, WorkspaceMember, WorkspaceProject } from '../../api/workspaces'
import { isBetween, monthCells, monthOf, shiftMonth, type CalendarCell } from '../../lib/calendar'
import { meetingBlocks, upcoming } from '../../lib/meeting'
import { DAY_LABELS } from '../../lib/schedule'

/** 한 칸에 보여 줄 할 일 수. 넘치면 "외 N개" (칸을 누르면 전부 보인다) */
const MAX_TASKS_IN_CELL = 2

const STATUS_LABELS: Record<TaskStatus, string> = { TODO: '할 일', IN_PROGRESS: '진행 중', DONE: '완료' }

/** "2026-12-20" → "12/20" */
const monthDay = (date: string) => `${Number(date.slice(5, 7))}/${Number(date.slice(8, 10))}`

/** 마감 할 일 배지 색: 완료면 회색(✓), 안 끝났는데 지났으면 빨강, 나머지는 보라. 색은 상태만 뜻한다 (사람별 색은 쓰지 않음) */
function taskColor(task: Task, today: string) {
  if (task.status === 'DONE') return 'gray'
  return task.dueDate !== null && task.dueDate < today ? 'red' : 'violet'
}

/** 할 일 배지 하나 (칸 안과 말풍선에서 같이 쓴다). 긴 제목은 …로 줄이고, 마우스를 올리면 전체 제목 */
function TaskBadge({ task, today }: { task: Task; today: string }) {
  return (
    <Badge size="xs" color={taskColor(task, today)} variant="light" tt="none" maw="100%" title={task.title}>
      {task.status === 'DONE' ? '✓ ' : ''}
      {task.title}
    </Badge>
  )
}

/**
 * 할 일이 있는 칸을 누르면 뜨는 말풍선: 그날 마감인 할 일 전체 + 담당자·상태 (#131 리뷰).
 * children(칸 내용)이 누르는 곳이 된다
 */
function DayTasksPopover({
                           date,
                           tasks,
                           members,
                           today,
                           children,
                         }: {
  date: string
  tasks: Task[]
  members: WorkspaceMember[]
  today: string
  children: ReactNode
}) {
  // 담당자가 팀을 나갔으면 members에 없다 (할 일 탭과 같은 표시)
  const assigneeName = (task: Task) =>
    task.assigneeId === null ? '담당 없음' : (members.find((m) => m.userId === task.assigneeId)?.name ?? '떠난 팀원')

  return (
    <Popover position="bottom" withArrow shadow="md" width={260}>
      <Popover.Target>
        <UnstyledButton
          aria-label={`${monthDay(date)} 마감 할 일 ${tasks.length}개 보기`}
          style={{ display: 'block', width: '100%', height: '100%' }}
        >
          {children}
        </UnstyledButton>
      </Popover.Target>
      <Popover.Dropdown>
        <Stack gap="sm">
          <Text size="xs" fw={700}>
            {monthDay(date)} 마감 할 일 {tasks.length}개
          </Text>
          {tasks.map((task) => (
            <Stack key={task.id} gap={2} align="flex-start">
              <TaskBadge task={task} today={today} />
              <Text size="xs" c="dimmed">
                {assigneeName(task)} · {STATUS_LABELS[task.status]}
              </Text>
            </Stack>
          ))}
        </Stack>
      </Popover.Dropdown>
    </Popover>
  )
}

/** 달력 칸 하나: 날짜, 프로젝트 기간이면 파란 배경, 시작·종료일, 모임 요일이면 모임 시간, 그날 마감인 할 일 */
function DayCell({
                   cell,
                   project,
                   meetings,
                   tasks,
                   members,
                   today,
                 }: {
  cell: CalendarCell
  project: WorkspaceProject
  meetings: { startHour: number; endHour: number }[]
  tasks: Task[]
  members: WorkspaceMember[]
  today: string
}) {
  const [hovered, setHovered] = useState(false)
  const inProject = isBetween(cell.date, project.startDate, project.endDate)
  const isToday = cell.date === today
  const hasTasks = tasks.length > 0
  const shown = tasks.slice(0, MAX_TASKS_IN_CELL)
  const hidden = tasks.length - shown.length

  // 오늘이면 파란 굵은 테두리, 할 일이 있는 칸에 마우스를 올리면 진한 테두리(누를 수 있다는 표시)
  const border = isToday
    ? '2px solid var(--mantine-color-blue-6)'
    : hasTasks && hovered
      ? '1px solid var(--mantine-color-gray-5)'
      : '1px solid var(--mantine-color-gray-2)'

  const content = (
    <Box
      p={6}
      mih={80}
      h="100%"
      onMouseEnter={() => setHovered(true)}
      onMouseLeave={() => setHovered(false)}
      style={{
        borderRadius: 6,
        background: inProject ? 'var(--mantine-color-blue-0)' : undefined,
        border,
        opacity: cell.inMonth ? 1 : 0.4,
        minWidth: 0, // 긴 할 일 제목이 칸을 밀어내지 않게 (아래 배지가 …로 줄어든다)
        cursor: hasTasks ? 'pointer' : undefined,
      }}
    >
      <Text size="xs" fw={isToday ? 700 : 500} c={cell.dayOfWeek === 6 ? 'red.6' : undefined}>
        {Number(cell.date.slice(8, 10))}
      </Text>
      <Stack gap={2} mt={4} align="flex-start">
        {cell.date === project.startDate && (
          <Badge size="xs" color="blue" variant="filled" tt="none">
            시작
          </Badge>
        )}
        {cell.date === project.endDate && (
          <Badge size="xs" color="blue" variant="filled" tt="none">
            종료
          </Badge>
        )}
        {/* 모임은 프로젝트 기간 안에서만 표시한다. 시간이 바뀌어도 지난 모임은 그때 시간으로 남는다 */}
        {meetings.map((m) => (
          <Badge key={m.startHour} size="xs" color="teal" variant="light" tt="none">
            모임 {m.startHour}~{m.endHour}시
          </Badge>
        ))}
        {shown.map((task) => (
          <TaskBadge key={task.id} task={task} today={today} />
        ))}
        {hidden > 0 && (
          <Text size="xs" c="dimmed">
            외 {hidden}개
          </Text>
        )}
      </Stack>
    </Box>
  )

  // 할 일이 있는 날만 칸 전체를 누를 수 있다 (1개여도 담당자·상태를 보려고 누를 수 있게, #131 리뷰)
  if (!hasTasks) return content
  return (
    <DayTasksPopover date={cell.date} tasks={tasks} members={members} today={today}>
      {content}
    </DayTasksPopover>
  )
}

/**
 * 협업 공간 "달력" 탭 (F16): 프로젝트 기간, 매주 모임 시간, 마감일이 있는 할 일(F9)을 월 달력에 보여 준다.
 * 할 일이 있는 날짜를 누르면 그날 할 일과 담당자가 보인다. 새 API 없이 협업 공간 응답만 쓴다
 */
export function CalendarTab({ workspace }: { workspace: Workspace }) {
  const { project, meetings, attendance, tasks, members } = workspace
  const today = attendance.today // 서버(서울) 기준 오늘. 브라우저 시간대와 상관없이 같은 날
  // 아직 시작 전인 프로젝트면 시작하는 달부터 보여 준다
  const firstMonth = monthOf(today < project.startDate ? project.startDate : today)
  const [month, setMonth] = useState(firstMonth)
  const cells = monthCells(month)

  // 마감일별로 할 일을 모아 둔다 (칸마다 전체 목록을 다시 훑지 않게)
  const tasksByDate = new Map<string, Task[]>()
  for (const task of tasks) {
    if (task.dueDate === null) continue
    tasksByDate.set(task.dueDate, [...(tasksByDate.get(task.dueDate) ?? []), task])
  }

  return (
    <Card withBorder radius="md" padding="lg">
      <Stack gap="md">
        <Group justify="space-between">
          <Group gap="xs">
            <ActionIcon variant="default" aria-label="이전 달" onClick={() => setMonth(shiftMonth(month, -1))}>
              ‹
            </ActionIcon>
            <Title order={4} w={120} ta="center">
              {month.year}년 {month.month}월
            </Title>
            <ActionIcon variant="default" aria-label="다음 달" onClick={() => setMonth(shiftMonth(month, 1))}>
              ›
            </ActionIcon>
            <Button variant="subtle" size="xs" onClick={() => setMonth(monthOf(today))}>
              오늘
            </Button>
          </Group>
          <Group gap="md">
            <Group gap={6}>
              <Box
                w={14}
                h={14}
                style={{
                  background: 'var(--mantine-color-blue-0)',
                  border: '1px solid var(--mantine-color-blue-3)',
                  borderRadius: 3,
                }}
              />
              <Text size="xs" c="dimmed">
                프로젝트 기간
              </Text>
            </Group>
            <Group gap={6}>
              <Badge size="xs" color="teal" variant="light" tt="none">
                모임
              </Badge>
              <Text size="xs" c="dimmed">
                모임 시간
              </Text>
            </Group>
            <Group gap={6}>
              <Badge size="xs" color="violet" variant="light" tt="none">
                할 일
              </Badge>
              <Text size="xs" c="dimmed">
                마감일 (날짜를 누르면 담당자)
              </Text>
            </Group>
          </Group>
        </Group>

        <SimpleGrid cols={7} spacing={4} verticalSpacing={4}>
          {DAY_LABELS.map((label, i) => (
            <Text key={label} ta="center" size="xs" fw={600} c={i === 6 ? 'red.6' : 'dimmed'}>
              {label}
            </Text>
          ))}
          {cells.map((cell) => (
            <DayCell
              key={cell.date}
              cell={cell}
              project={project}
              meetings={
                isBetween(cell.date, project.startDate, project.endDate)
                  ? meetingBlocks(meetings, cell.date)
                  : []
              }
              tasks={tasksByDate.get(cell.date) ?? []}
              members={members}
              today={today}
            />
          ))}
        </SimpleGrid>

        {upcoming(meetings).length === 0 && (
          <Text size="sm" c="dimmed">
            팀장이 일정 맞추기에서 모임 시간을 정하면 달력에 표시돼요.
          </Text>
        )}
      </Stack>
    </Card>
  )
}