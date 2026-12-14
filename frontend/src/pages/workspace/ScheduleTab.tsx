import { Badge, Box, Button, Card, Center, Group, Loader, SimpleGrid, Stack, Text, Title, Tooltip, UnstyledButton } from '@mantine/core'
import { notifications } from '@mantine/notifications'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useEffect, useState, type CSSProperties } from 'react'
import { fetchMyProfile } from '../../api/profile'
import {
  chooseMeetingTime,
  fetchAvailability,
  saveMyAvailability,
  workspaceKeys,
  type MemberAvailability,
  type Workspace,
} from '../../api/workspaces'
import {
  DAY_LABELS,
  DAYS,
  EMPTY_SLOTS,
  HOUR_LIST,
  formatRange,
  isOn,
  recommendMeetingTimes,
  shortName,
  slotIndex,
  slotsFromProfile,
  type Recommendation,
} from '../../lib/schedule'

const GRID: CSSProperties = {
  display: 'grid',
  gridTemplateColumns: `40px repeat(${DAYS}, 1fr)`,
  gap: 4,
  userSelect: 'none',
}
const CELL_HEIGHT = 28

function DayHeader() {
  return (
    <>
      <span />
      {DAY_LABELS.map((day) => (
        <Text key={day} size="sm" c="dimmed" ta="center">
          {day}
        </Text>
      ))}
    </>
  )
}

function HourLabel({ hour }: { hour: number }) {
  return (
    <Text size="xs" c="dimmed" ta="right" pr={4} style={{ lineHeight: `${CELL_HEIGHT}px` }}>
      {hour}시
    </Text>
  )
}

function Legend({ items }: { items: { label: string; style: CSSProperties }[] }) {
  return (
    <Group gap="md">
      {items.map((item) => (
        <Group key={item.label} gap={6}>
          <Box w={22} h={16} style={{ borderRadius: 4, ...item.style }} />
          <Text size="sm" c="dimmed">
            {item.label}
          </Text>
        </Group>
      ))}
    </Group>
  )
}

const ON: CSSProperties = { background: 'var(--mantine-color-blue-6)' }
const OFF: CSSProperties = { background: 'var(--mantine-color-gray-1)' }
const PAINTING: CSSProperties = { background: 'var(--mantine-color-blue-3)', outline: '2px solid var(--mantine-color-blue-6)', outlineOffset: -2 }
const ERASING: CSSProperties = { background: 'var(--mantine-color-gray-0)', outline: '2px dashed var(--mantine-color-gray-5)', outlineOffset: -2 }

type Drag = { mode: '1' | '0'; cells: Set<number> }

/** 내 가능 시간: 칸을 끌어서 칠하고, 칠한 칸에서 시작하면 지운다. 저장해야 팀에 반영된다 */
function MyAvailabilityCard({ projectId, saved }: { projectId: number; saved: string | null }) {
  const queryClient = useQueryClient()
  const [edited, setEdited] = useState<string | null>(null)
  const [drag, setDrag] = useState<Drag | null>(null)
  const current = edited ?? saved ?? EMPTY_SLOTS
  const dirty = edited !== null && edited !== (saved ?? EMPTY_SLOTS)

  // 칸 밖에서 마우스를 떼도 칠하기를 끝낸다
  useEffect(() => {
    if (!drag) return
    const finish = () => {
      const chars = current.split('')
      drag.cells.forEach((index) => (chars[index] = drag.mode))
      setEdited(chars.join(''))
      setDrag(null)
    }
    window.addEventListener('mouseup', finish)
    return () => window.removeEventListener('mouseup', finish)
  }, [drag, current])

  const save = useMutation({
    mutationFn: () => saveMyAvailability(projectId, current),
    onSuccess: () => {
      setEdited(null)
      notifications.show({ color: 'teal', message: '가능 시간을 저장했어요' })
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['workspaces'] }),
  })

  const fillFromProfile = useMutation({
    mutationFn: () => queryClient.fetchQuery({ queryKey: ['me', 'profile'], queryFn: ({ signal }) => fetchMyProfile(signal) }),
    onSuccess: (profile) => {
      if (profile.timeSlots.length === 0) {
        notifications.show({ color: 'gray', message: '프로필에 적은 활동 시간대가 없어요' })
        return
      }
      setEdited(slotsFromProfile(profile.timeSlots))
      notifications.show({ color: 'blue', message: '프로필 시간대로 채웠어요. 고친 뒤 저장해 주세요' })
    },
  })

  function cellStyle(index: number): CSSProperties {
    if (drag?.cells.has(index)) return drag.mode === '1' ? PAINTING : ERASING
    return current[index] === '1' ? ON : OFF
  }

  return (
    <Card withBorder radius="md" padding="lg">
      <Stack gap="md">
        <Group justify="space-between" align="flex-start" wrap="nowrap">
          <div>
            <Title order={4}>내 가능 시간</Title>
            <Text size="sm" c="dimmed">
              칸을 끌어서 칠하고, 다시 끌면 지워져요 · 매주 반복
            </Text>
          </div>
          <Group gap="xs" wrap="nowrap">
            <Button variant="default" size="xs" loading={fillFromProfile.isPending} onClick={() => fillFromProfile.mutate()}>
              프로필 시간대로 채우기
            </Button>
            <Button size="xs" disabled={!dirty} loading={save.isPending} onClick={() => save.mutate()}>
              저장
            </Button>
          </Group>
        </Group>

        <Box style={GRID}>
          <DayHeader />
          {HOUR_LIST.map((hour) => (
            <Box key={hour} style={{ display: 'contents' }}>
              <HourLabel hour={hour} />
              {DAY_LABELS.map((dayLabel, day) => {
                const index = slotIndex(day, hour)
                return (
                  <Box
                    key={dayLabel}
                    role="checkbox"
                    aria-checked={current[index] === '1'}
                    aria-label={`${dayLabel} ${hour}시`}
                    h={CELL_HEIGHT}
                    style={{ borderRadius: 4, cursor: 'pointer', ...cellStyle(index) }}
                    onMouseDown={(event) => {
                      event.preventDefault()
                      setDrag({ mode: current[index] === '1' ? '0' : '1', cells: new Set([index]) })
                    }}
                    onMouseEnter={() => {
                      if (drag && !drag.cells.has(index)) setDrag({ ...drag, cells: new Set(drag.cells).add(index) })
                    }}
                  />
                )
              })}
            </Box>
          ))}
        </Box>

        <Group justify="space-between">
          <Legend
            items={[
              { label: '가능', style: ON },
              { label: '지금 끌어서 칠하는 중', style: PAINTING },
              { label: '안 됨', style: OFF },
            ]}
          />
          {dirty && (
            <Text size="sm" c="orange.7">
              저장하지 않은 변경이 있어요
            </Text>
          )}
        </Group>
      </Stack>
    </Card>
  )
}

const HEAT = ['var(--mantine-color-gray-1)', '#c3fae8', '#63e6be', '#20c997', '#087f5b']

function heatLevel(count: number, total: number) {
  if (count === 0 || total === 0) return 0
  return Math.max(1, Math.ceil((count / total) * 4))
}

/** 팀 겹침: 진할수록 많이 겹친다. 칸에 올리면 되는 사람이 보인다 */
function TeamOverlapCard({ members }: { members: MemberAvailability[] }) {
  const total = members.length
  const submitted = members.filter((m) => m.slots !== null).length

  return (
    <Card withBorder radius="md" padding="lg">
      <Stack gap="md">
        <div>
          <Title order={4}>팀 겹침</Title>
          <Text size="sm" c="dimmed">
            진할수록 많이 겹쳐요 · {total}명 중 {submitted}명 입력 완료
          </Text>
        </div>

        <Box style={GRID}>
          <DayHeader />
          {HOUR_LIST.map((hour) => (
            <Box key={hour} style={{ display: 'contents' }}>
              <HourLabel hour={hour} />
              {DAY_LABELS.map((dayLabel, day) => {
                const available = members.filter((m) => isOn(m.slots, day, hour))
                const level = heatLevel(available.length, total)
                const cell = <Box h={CELL_HEIGHT} style={{ borderRadius: 4, background: HEAT[level] }} />
                if (available.length === 0) return <Box key={dayLabel}>{cell}</Box>
                return (
                  <Tooltip
                    key={dayLabel}
                    withArrow
                    color="dark"
                    label={
                      <Stack gap={2}>
                        <Text size="sm">
                          {dayLabel} {hour}:00 ~ {hour + 1}:00 ·{' '}
                          <b>{available.length === total ? `${total}명 모두` : `${available.length}명`}</b>
                        </Text>
                        <Text size="sm">{available.map((m) => shortName(m.name)).join(' · ')}</Text>
                      </Stack>
                    }
                  >
                    {cell}
                  </Tooltip>
                )
              })}
            </Box>
          ))}
        </Box>

        <Group gap={6}>
          <Text size="sm" c="dimmed">
            0명
          </Text>
          {HEAT.map((color) => (
            <Box key={color} w={18} h={16} style={{ borderRadius: 4, background: color }} />
          ))}
          <Text size="sm" c="dimmed">
            {total}명 (모두)
          </Text>
        </Group>
      </Stack>
    </Card>
  )
}

function attendeeBadge(rec: Recommendation, total: number) {
  if (rec.attendees.length === total) {
    return (
      <Badge variant="filled" tt="none" size="lg">
        {total}명 모두
      </Badge>
    )
  }
  const names = rec.missing.map((m) => shortName(m.name))
  const shown = names.length > 2 ? `${names.slice(0, 2).join('·')} 외 ${names.length - 2}명` : names.join('·')
  return (
    <Badge variant="light" color="teal" tt="none" size="lg">
      {rec.attendees.length}명 · {shown} 빠짐
    </Badge>
  )
}

/** 추천 모임 시간. 팀장이 하나를 고르면 "한눈에 보기"의 이번 주 모임 시간에 보인다 */
function RecommendationCard({ workspace, members }: { workspace: Workspace; members: MemberAvailability[] }) {
  const queryClient = useQueryClient()
  const recommendations = recommendMeetingTimes(members)
  const { meeting, leader } = workspace

  const choose = useMutation({
    mutationFn: (rec: Recommendation) =>
      chooseMeetingTime(workspace.project.id, { dayOfWeek: rec.dayOfWeek, startHour: rec.startHour, endHour: rec.endHour }),
    onSuccess: (_, rec) =>
      notifications.show({ color: 'teal', message: `모임 시간을 ${formatRange(rec.dayOfWeek, rec.startHour, rec.endHour)}로 정했어요` }),
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['workspaces'] }),
  })

  const isChosen = (rec: Recommendation) =>
    meeting?.dayOfWeek === rec.dayOfWeek && meeting.startHour === rec.startHour && meeting.endHour === rec.endHour

  return (
    <Card withBorder radius="md" padding="lg">
      <Stack gap="md">
        <Group justify="space-between" align="baseline">
          <Group gap={6} align="baseline">
            <Title order={4}>추천 모임 시간</Title>
            <Text size="sm" c="dimmed">
              · 2시간 연속으로 많이 겹치는 순
            </Text>
          </Group>
          <Text size="sm" c="dimmed">
            {leader ? '하나를 누르면 이번 주 모임 시간으로 정해져요' : '팀장이 고른 시간이 한눈에 보기에 보여요'}
          </Text>
        </Group>

        {recommendations.length === 0 ? (
          <Text size="sm" c="dimmed">
            2명 이상 겹치는 2시간이 아직 없어요. 팀원들이 가능 시간을 적으면 추천해 드려요.
          </Text>
        ) : (
          <SimpleGrid cols={3}>
            {recommendations.map((rec) => {
              const chosen = isChosen(rec)
              return (
                <UnstyledButton
                  key={`${rec.dayOfWeek}-${rec.startHour}`}
                  disabled={!leader || choose.isPending}
                  onClick={() => choose.mutate(rec)}
                  aria-pressed={chosen}
                  style={{
                    border: `${chosen ? 2 : 1}px solid var(--mantine-color-${chosen ? 'blue-6' : 'gray-3'})`,
                    borderRadius: 8,
                    padding: chosen ? '11px 15px' : '12px 16px',
                    cursor: leader ? 'pointer' : 'default',
                    background: chosen ? 'var(--mantine-color-blue-0)' : undefined,
                  }}
                >
                  <Group justify="space-between" wrap="nowrap">
                    <Stack gap={2}>
                      <Text fw={700} fz="lg">
                        {formatRange(rec.dayOfWeek, rec.startHour, rec.endHour)}
                      </Text>
                      {chosen && (
                        <Text size="xs" c="blue.7" fw={600}>
                          ✓ 이번 주 모임 시간
                        </Text>
                      )}
                    </Stack>
                    {attendeeBadge(rec, members.length)}
                  </Group>
                </UnstyledButton>
              )
            })}
          </SimpleGrid>
        )}

        {meeting && !recommendations.some(isChosen) && (
          <Text size="sm" c="dimmed">
            지금 모임 시간은 <b>{formatRange(meeting.dayOfWeek, meeting.startHour, meeting.endHour)}</b>이에요. 가능 시간이
            바뀌어 추천에서 빠졌어요.
          </Text>
        )}
      </Stack>
    </Card>
  )
}

export function ScheduleTab({ workspace }: { workspace: Workspace }) {
  const projectId = workspace.project.id
  const availability = useQuery({
    queryKey: workspaceKeys.availability(projectId),
    queryFn: ({ signal }) => fetchAvailability(projectId, signal),
  })

  if (availability.isPending) {
    return (
      <Center h={300}>
        <Loader />
      </Center>
    )
  }
  if (availability.isError) {
    return (
      <Center h={300}>
        <Stack align="center" gap="xs">
          <Text fw={600}>가능 시간을 불러오지 못했어요</Text>
          <Button variant="light" onClick={() => void availability.refetch()}>
            다시 시도
          </Button>
        </Stack>
      </Center>
    )
  }

  const members = availability.data
  const mine = members.find((m) => m.userId === workspace.myUserId)?.slots ?? null

  return (
    <Stack gap="lg">
      <SimpleGrid cols={2} spacing="lg">
        <MyAvailabilityCard projectId={projectId} saved={mine} />
        <TeamOverlapCard members={members} />
      </SimpleGrid>
      <RecommendationCard workspace={workspace} members={members} />
    </Stack>
  )
}
