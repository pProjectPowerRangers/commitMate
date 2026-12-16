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
import { useState } from 'react'
import type { MeetingTime, Task, Workspace, WorkspaceProject } from '../../api/workspaces'
import { isBetween, monthCells, monthOf, shiftMonth, type CalendarCell } from '../../lib/calendar'
import { DAY_LABELS } from '../../lib/schedule'

/** 한 칸에 보여 줄 할 일 수. 넘치면 "외 N개"를 누르면 전부 보인다 */
const MAX_TASKS_IN_CELL = 2

/** "2026-12-20" → "12/20" */
const monthDay = (date: string) => `${Number(date.slice(5, 7))}/${Number(date.slice(8, 10))}`

/** 마감 할 일 배지 색: 완료면 회색(✓), 안 끝났는데 지났으면 빨강, 나머지는 보라 */
function taskColor(task: Task, today: string) {
  if (task.status === 'DONE') return 'gray'
  return task.dueDate !== null && task.dueDate < today ? 'red' : 'violet'
}

/** 할 일 배지 하나 (칸 안과 "외 N개" 말풍선에서 같이 쓴다). 긴 제목은 …로 줄이고, 마우스를 올리면 전체 제목 */
function TaskBadge({ task, today }: { task: Task; today: string }) {
  return (
    <Badge size="xs" color={taskColor(task, today)} variant="light" tt="none" maw="100%" title={task.title}>
      {task.status === 'DONE' ? '✓ ' : ''}
      {task.title}
    </Badge>
  )
}

/** 달력 칸 하나: 날짜, 프로젝트 기간이면 파란 배경, 시작·종료일, 모임 요일이면 모임 시간, 그날 마감인 할 일 */
function DayCell({
                   cell,
                   project,
                   meeting,
                   tasks,
                   today,
                 }: {
  cell: CalendarCell
  project: WorkspaceProject
  meeting: MeetingTime | null
  tasks: Task[]
  today: string
}) {
  const inProject = isBetween(cell.date, project.startDate, project.endDate)
  const isToday = cell.date === today
  const shown = tasks.slice(0, MAX_TASKS_IN_CELL)
  const hidden = tasks.length - shown.length

  return (
    <Box
      p={6}
      mih={80}
      style={{
        borderRadius: 6,
        background: inProject ? 'var(--mantine-color-blue-0)' : undefined,
        border: isToday ? '2px solid var(--mantine-color-blue-6)' : '1px solid var(--mantine-color-gray-2)',
        opacity: cell.inMonth ? 1 : 0.4,
        minWidth: 0, // 긴 할 일 제목이 칸을 밀어내지 않게 (아래 배지가 …로 줄어든다)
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
        {/* 모임은 프로젝트 기간 안에서만 매주 표시한다 */}
        {meeting && inProject && cell.dayOfWeek === meeting.dayOfWeek && (
          <Badge size="xs" color="teal" variant="light" tt="none">
            모임 {meeting.startHour}~{meeting.endHour}시
          </Badge>
        )}
        {shown.map((task) => (
          <TaskBadge key={task.id} task={task} today={today} />
        ))}
        {/* 칸에 다 못 넣은 할 일은 "외 N개"를 누르면 그날 할 일 전체가 말풍선으로 뜬다 (#131 리뷰) */}
        {hidden > 0 && (
          <Popover position="bottom" withArrow shadow="md" width={240}>
            <Popover.Target>
              <UnstyledButton aria-label={`${monthDay(cell.date)} 마감 할 일 모두 보기`}>
                <Text size="xs" c="blue.7" td="underline">
                  외 {hidden}개
                </Text>
              </UnstyledButton>
            </Popover.Target>
            <Popover.Dropdown>
              <Stack gap={6} align="flex-start">
                <Text size="xs" fw={700}>
                  {monthDay(cell.date)} 마감 할 일 {tasks.length}개
                </Text>
                {tasks.map((task) => (
                  <TaskBadge key={task.id} task={task} today={today} />
                ))}
              </Stack>
            </Popover.Dropdown>
          </Popover>
        )}
      </Stack>
    </Box>
  )
}

/**
 * 협업 공간 "달력" 탭 (F16): 프로젝트 기간, 매주 모임 시간, 마감일이 있는 할 일(F9)을 월 달력에 보여 준다.
 * 새 API 없이 협업 공간 응답만 쓴다
 */
export function CalendarTab({ workspace }: { workspace: Workspace }) {
  const { project, meeting, attendance, tasks } = workspace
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
                매주 모임
              </Text>
            </Group>
            <Group gap={6}>
              <Badge size="xs" color="violet" variant="light" tt="none">
                할 일
              </Badge>
              <Text size="xs" c="dimmed">
                마감일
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
              meeting={meeting}
              tasks={tasksByDate.get(cell.date) ?? []}
              today={today}
            />
          ))}
        </SimpleGrid>

        {!meeting && (
          <Text size="sm" c="dimmed">
            팀장이 일정 맞추기에서 모임 시간을 고르면 달력에 매주 표시돼요.
          </Text>
        )}
      </Stack>
    </Card>
  )
}