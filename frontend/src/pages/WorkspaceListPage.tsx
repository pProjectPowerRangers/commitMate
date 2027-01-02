import { Badge, Button, Card, Center, Group, Stack, Text, Title } from '@mantine/core'
import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router'
import { fetchMyWorkspaces, workspaceKeys, type WorkspaceSummary } from '../api/workspaces'
import { MemberAvatars } from '../components/MemberAvatars'
import { PageLoader } from '../components/PageLoader'
import { ROLE_LABELS, STATUS_COLORS, STATUS_LABELS } from '../constants/labels'
import { shortDate } from '../lib/date'
import { formatRangeShort } from '../lib/schedule'

function Stat({ value, label }: { value: string; label: string }) {
  return (
    <Stack gap={0} align="center" w={110}>
      <Text fz={26} fw={700} lh={1.2}>
        {value}
      </Text>
      <Text size="sm" c="dimmed">
        {label}
      </Text>
    </Stack>
  )
}

/** 카드 한 줄에 보여 줄 모임 수 */
const MAX_MEETINGS = 3

/** 카드 셋째 줄: 모임 시간이 정해졌으면 그 시간, 아니면 가능 시간을 안 적은 팀원 수 */
function ScheduleHint({ workspace }: { workspace: WorkspaceSummary }) {
  const { meetings, missingAvailabilityCount } = workspace
  if (meetings.length > 0) {
    return (
      <Text size="sm" c="dimmed">
        모임 시간{' '}
        <Text span fw={700} c="teal.7">
          {meetings
            .slice(0, MAX_MEETINGS)
            .map((m) => formatRangeShort(m.dayOfWeek, m.startHour, m.endHour))
            .join(' · ')}
          {meetings.length > MAX_MEETINGS && ` 외 ${meetings.length - MAX_MEETINGS}개`}
        </Text>
      </Text>
    )
  }
  if (missingAvailabilityCount > 0) {
    return (
      <Text size="sm" c="dimmed">
        아직 가능 시간을 안 적은 팀원{' '}
        <Text span fw={700} c="orange.7">
          {missingAvailabilityCount}명
        </Text>
      </Text>
    )
  }
  return (
    <Text size="sm" c="dimmed">
      모두 가능 시간을 적었어요. {workspace.leader ? '일정 맞추기에서 모임 시간을 정해 주세요' : '팀장이 모임 시간을 고르면 보여요'}
    </Text>
  )
}

function WorkspaceCard({ workspace }: { workspace: WorkspaceSummary }) {
  const { project } = workspace
  return (
    <Card withBorder radius="md" padding="lg">
      <Group justify="space-between" wrap="nowrap" gap="xl">
        <Stack gap={8} style={{ minWidth: 0 }}>
          <Group gap={8} wrap="nowrap">
            <Text fw={700} fz="lg" truncate>
              {project.title}
            </Text>
            {workspace.leader && (
              <Badge variant="light" tt="none">
                팀장
              </Badge>
            )}
            <Badge variant="light" color={STATUS_COLORS[project.status]} tt="none">
              {STATUS_LABELS[project.status]}
            </Badge>
          </Group>
          <Text size="sm" c="dimmed">
            내 역할 {ROLE_LABELS[workspace.myRole]} · 팀원 {workspace.members.length}명 · {shortDate(project.startDate)} ~{' '}
            {shortDate(project.endDate)}
          </Text>
          <Group gap="sm" wrap="nowrap">
            <MemberAvatars members={workspace.members} size={30} />
            <ScheduleHint workspace={workspace} />
          </Group>
        </Stack>

        <Group gap="lg" wrap="nowrap">
          <Stat value={`${workspace.todayCheckedIn}/${workspace.members.length}`} label="오늘 체크인" />
          <Stat value={String(workspace.linkCount)} label="링크" />
          <Button component={Link} to={`/workspaces/${project.id}`} size="md" ml="md">
            들어가기 →
          </Button>
        </Group>
      </Group>
    </Card>
  )
}

/** 협업 공간 목록 — 내가 속한 팀 중 팀원이 2명 이상인 프로젝트 (로그인 필요) */
export default function WorkspaceListPage() {
  const workspaces = useQuery({
    queryKey: workspaceKeys.list,
    queryFn: ({ signal }) => fetchMyWorkspaces(signal),
    refetchInterval: 30_000,
    meta: { handlesError: true },
  })

  return (
    <Stack gap="lg">
      <div>
        <Title order={2}>협업 공간</Title>
        <Text c="dimmed" size="sm">
          팀이 꾸려진 프로젝트만 보여요. 팀원끼리만 들어올 수 있어요.
        </Text>
      </div>

      {workspaces.isPending ? (
        <PageLoader />
      ) : workspaces.isError ? (
        <Center h={200}>
          <Stack align="center" gap="xs">
            <Text fw={600}>협업 공간을 불러오지 못했어요</Text>
            <Text c="dimmed" size="sm">
              {workspaces.error.message}
            </Text>
            <Button variant="light" loading={workspaces.isFetching} onClick={() => void workspaces.refetch()}>
              다시 시도
            </Button>
          </Stack>
        </Center>
      ) : workspaces.data.length === 0 ? (
        <Center h={220}>
          <Stack align="center" gap="xs">
            <Text fw={600}>아직 꾸려진 팀이 없어요</Text>
            <Text c="dimmed" size="sm">
              지원이 승인되거나 내 프로젝트에 팀원이 들어오면 여기에 협업 공간이 생겨요.
            </Text>
            <Button component={Link} to="/" variant="light">
              프로젝트 찾기
            </Button>
          </Stack>
        </Center>
      ) : (
        <Stack gap="md">
          {workspaces.data.map((workspace) => (
            <WorkspaceCard key={workspace.project.id} workspace={workspace} />
          ))}
        </Stack>
      )}
    </Stack>
  )
}