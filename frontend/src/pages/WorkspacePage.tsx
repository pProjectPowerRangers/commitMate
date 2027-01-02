import { Anchor, Badge, Box, Button, Card, Center, Group, SimpleGrid, Stack, Tabs, Text, Title } from '@mantine/core'
import { useQuery } from '@tanstack/react-query'
import { Link, useParams, useSearchParams } from 'react-router'
import { ApiError } from '../api/errors'
import { fetchWorkspace, workspaceKeys, type Workspace } from '../api/workspaces'
import { MemberAvatars } from '../components/MemberAvatars'
import { PageLoader } from '../components/PageLoader'
import { STATUS_COLORS, STATUS_LABELS } from '../constants/labels'
import { shortDate } from '../lib/date'
import { repeatLabel, upcoming, weeklyOf } from '../lib/meeting'
import { formatRange } from '../lib/schedule'
import NotFoundPage from './NotFoundPage'
import { AttendanceCard } from './workspace/AttendanceCard'
import { CalendarTab } from './workspace/CalendarTab'
import { LinksCard } from './workspace/LinksCard'
import { ProgressCard } from './workspace/ProgressCard'
import { ScheduleTab } from './workspace/ScheduleTab'
import { TasksTab } from './workspace/TasksTab'

type TabValue = 'overview' | 'tasks' | 'calendar' | 'schedule' | 'links'

/** 주소의 ?tab= 값을 탭으로 바꾼다. 모르는 값이면 한눈에 보기 */
function toTab(value: string | null): TabValue {
  return value === 'tasks' || value === 'calendar' || value === 'schedule' || value === 'links' ? value : 'overview'
}

/** 정해진 모임: 가까운 순. 앞으로 바뀔 시간도 "1/14(목)부터 매주"처럼 미리 보인다 */
function MeetingBox({ workspace, onOpenSchedule }: { workspace: Workspace; onOpenSchedule: () => void }) {
  const { members, leader, attendance } = workspace
  const meetings = upcoming(workspace.meetings)
  const weeklyCount = weeklyOf(workspace.meetings).length

  return (
    <Box
      p="md"
      style={{ borderRadius: 8, background: `var(--mantine-color-${meetings.length > 0 ? 'teal' : 'gray'}-0)` }}
    >
      <Group justify="space-between" wrap="nowrap" align="flex-start">
        <Stack gap="xs">
          <Text size="sm" fw={700} c={meetings.length > 0 ? 'teal.8' : 'dimmed'}>
            모임 시간{weeklyCount > 0 && ` · 주 ${weeklyCount}회`}
          </Text>
          {meetings.length === 0 && (
            <Text size="sm">
              {leader ? '일정 맞추기에서 모임 시간을 정해 주세요.' : '팀장이 아직 모임 시간을 정하지 않았어요.'}
            </Text>
          )}
          {meetings.map((m) => (
            <div key={m.id}>
              <Text fw={700} fz="lg">
                {formatRange(m.dayOfWeek, m.startHour, m.endHour)}
              </Text>
              <Text size="sm" c="dimmed">
                {repeatLabel(m, attendance.today)} ·{' '}
                {m.attendeeIds.length === members.length
                  ? `${members.length}명 모두 돼요`
                  : `${m.attendeeIds.length}/${members.length}명 가능`}
              </Text>
            </div>
          ))}
        </Stack>
        <Button variant="default" size="xs" onClick={onOpenSchedule} style={{ flexShrink: 0 }}>
          일정 맞추기 →
        </Button>
      </Group>
    </Box>
  )
}

/** 한눈에 보기 왼쪽 칸: 모임 시간 (링크 카드 아래에 있던 것을 따로 뺐다) */
function MeetingCard({ workspace, onOpenSchedule }: { workspace: Workspace; onOpenSchedule: () => void }) {
  return (
    <Card withBorder radius="md" padding="lg" h="100%">
      <Stack gap="md">
        <Title order={4}>모임</Title>
        <MeetingBox workspace={workspace} onOpenSchedule={onOpenSchedule} />
      </Stack>
    </Card>
  )
}

/** 협업 공간 상세: 한눈에 보기(진행 단계·모임·출석) / 할 일 / 달력 / 일정 맞추기 / 링크 (팀원만, 로그인 필요) */
export default function WorkspacePage() {
  const projectId = Number(useParams().projectId)
  const [searchParams, setSearchParams] = useSearchParams()
  const tab = toTab(searchParams.get('tab'))
  const setTab = (value: TabValue) => setSearchParams(value === 'overview' ? {} : { tab: value }, { replace: true })

  const workspace = useQuery({
    queryKey: workspaceKeys.detail(projectId),
    queryFn: ({ signal }) => fetchWorkspace(projectId, signal),
    enabled: Number.isInteger(projectId) && projectId > 0,
    refetchInterval: 30_000,
    meta: { handlesError: true },
  })

  if (!Number.isInteger(projectId) || projectId <= 0) return <NotFoundPage />
  if (workspace.isPending) return <PageLoader />
  if (workspace.isError) {
    const forbidden = workspace.error instanceof ApiError && workspace.error.status === 403
    return (
      <Center h={300}>
        <Stack align="center" gap="xs">
          <Text fw={600}>{forbidden ? '이 팀의 팀원만 들어올 수 있어요' : '협업 공간을 불러오지 못했어요'}</Text>
          <Text c="dimmed" size="sm">
            {workspace.error.message}
          </Text>
          {forbidden ? (
            <Button component={Link} to="/workspaces" variant="light">
              내 협업 공간 목록
            </Button>
          ) : (
            <Button variant="light" loading={workspace.isFetching} onClick={() => void workspace.refetch()}>
              다시 시도
            </Button>
          )}
        </Stack>
      </Center>
    )
  }

  const data = workspace.data
  const { project } = data
  const openTaskCount = data.tasks.filter((task) => task.status !== 'DONE').length

  return (
    <Stack gap="lg">
      <Group justify="space-between" align="flex-end" wrap="nowrap">
        <Stack gap={4} style={{ minWidth: 0 }}>
          <Anchor component={Link} to="/workspaces" size="sm" c="dimmed">
            협업 공간 ›
          </Anchor>
          <Group gap="sm" wrap="nowrap">
            <Title order={2} style={{ whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
              {project.title}
            </Title>
            <Badge variant="light" color={STATUS_COLORS[project.status]} tt="none" size="lg">
              {STATUS_LABELS[project.status]}
            </Badge>
          </Group>
          <Text c="dimmed" size="sm">
            {shortDate(project.startDate)} ~ {shortDate(project.endDate)} · 팀원 {data.members.length}명
          </Text>
        </Stack>
        <Group gap="md" wrap="nowrap">
          <MemberAvatars members={data.members} />
          <Button component={Link} to={`/projects/${project.id}`} variant="default">
            프로젝트 상세
          </Button>
        </Group>
      </Group>

      <Tabs value={tab} onChange={(value) => setTab(toTab(value))} keepMounted={false}>
        <Tabs.List>
          <Tabs.Tab value="overview" fz="md" px="lg">
            한눈에 보기
          </Tabs.Tab>
          <Tabs.Tab value="tasks" fz="md" px="lg">
            할 일{' '}
            <Text span c="dimmed" fz="sm">
              {openTaskCount}
            </Text>
          </Tabs.Tab>
          <Tabs.Tab value="calendar" fz="md" px="lg">
            달력
          </Tabs.Tab>
          <Tabs.Tab value="schedule" fz="md" px="lg">
            일정 맞추기
          </Tabs.Tab>
          <Tabs.Tab value="links" fz="md" px="lg">
            링크{' '}
            <Text span c="dimmed" fz="sm">
              {data.links.length}
            </Text>
          </Tabs.Tab>
        </Tabs.List>

        <Tabs.Panel value="overview" pt="lg">
          <Stack gap="lg">
            <ProgressCard workspace={data} />
            <SimpleGrid cols={2} spacing="lg">
              <MeetingCard workspace={data} onOpenSchedule={() => setTab('schedule')} />
              <AttendanceCard workspace={data} />
            </SimpleGrid>
          </Stack>
        </Tabs.Panel>

        <Tabs.Panel value="tasks" pt="lg">
          <TasksTab workspace={data} />
        </Tabs.Panel>

        <Tabs.Panel value="calendar" pt="lg">
          <CalendarTab workspace={data} />
        </Tabs.Panel>

        <Tabs.Panel value="schedule" pt="lg">
          <ScheduleTab workspace={data} />
        </Tabs.Panel>

        <Tabs.Panel value="links" pt="lg">
          {/* 모임 시간은 한눈에 보기로 옮겨서 링크 카드 아래(footer)는 비운다 */}
          <LinksCard projectId={project.id} links={data.links} footer={null} />
        </Tabs.Panel>
      </Tabs>
    </Stack>
  )
}