import { ActionIcon, Badge, Box, Button, Card, Group, SimpleGrid, Stack, Text, Title } from '@mantine/core'
import { useState } from 'react'
import type { MeetingTime, Workspace, WorkspaceProject } from '../../api/workspaces'
import { isBetween, monthCells, monthOf, shiftMonth, type CalendarCell } from '../../lib/calendar'
import { DAY_LABELS } from '../../lib/schedule'

/** 달력 칸 하나: 날짜, 프로젝트 기간이면 파란 배경, 시작·종료일 배지, 모임 요일이면 모임 시간 */
function DayCell({
                   cell,
                   project,
                   meeting,
                   today,
                 }: {
  cell: CalendarCell
  project: WorkspaceProject
  meeting: MeetingTime | null
  today: string
}) {
  const inProject = isBetween(cell.date, project.startDate, project.endDate)
  const isToday = cell.date === today

  return (
    <Box
      p={6}
      mih={80}
      style={{
        borderRadius: 6,
        background: inProject ? 'var(--mantine-color-blue-0)' : undefined,
        border: isToday ? '2px solid var(--mantine-color-blue-6)' : '1px solid var(--mantine-color-gray-2)',
        opacity: cell.inMonth ? 1 : 0.4,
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
      </Stack>
    </Box>
  )
}

/** 협업 공간 "달력" 탭 (F16): 프로젝트 기간과 매주 모임 시간을 월 달력에 보여 준다. 새 API 없이 협업 공간 응답만 쓴다 */
export function CalendarTab({ workspace }: { workspace: Workspace }) {
  const { project, meeting, attendance } = workspace
  const today = attendance.today // 서버(서울) 기준 오늘. 브라우저 시간대와 상관없이 같은 날
  // 아직 시작 전인 프로젝트면 시작하는 달부터 보여 준다
  const firstMonth = monthOf(today < project.startDate ? project.startDate : today)
  const [month, setMonth] = useState(firstMonth)
  const cells = monthCells(month)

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
          </Group>
        </Group>

        <SimpleGrid cols={7} spacing={4} verticalSpacing={4}>
          {DAY_LABELS.map((label, i) => (
            <Text key={label} ta="center" size="xs" fw={600} c={i === 6 ? 'red.6' : 'dimmed'}>
              {label}
            </Text>
          ))}
          {cells.map((cell) => (
            <DayCell key={cell.date} cell={cell} project={project} meeting={meeting} today={today} />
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