import { Badge, Box, Button, Card, Center, Group, Loader, SimpleGrid, Stack, Text, Title, Tooltip, UnstyledButton } from '@mantine/core'
import { notifications } from '@mantine/notifications'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useEffect, useState, type CSSProperties } from 'react'
import { fetchMyProfile } from '../../api/profile'
import {
  fetchAvailability,
  saveMyAvailability,
  workspaceKeys,
  type Meeting,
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
import { dragLimit, isInside, splitMembers, upcoming, type TimeRange } from '../../lib/meeting'
import { DeleteMeetingModal } from './DeleteMeetingModal'
import { MeetingListCard } from './MeetingListCard'
import { MeetingModal } from './MeetingModal'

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

const PICKED: CSSProperties = { outline: '2px solid var(--mantine-color-blue-6)', outlineOffset: -2 }
const DELETING: CSSProperties = { boxShadow: 'inset 0 0 0 2px var(--mantine-color-red-6)', opacity: 0.45 }
const MEETING: CSSProperties = { boxShadow: 'inset 0 0 0 2px var(--mantine-color-orange-5)' }

/** 팀장이 끌고 있는 칸. 시작한 요일 안에서만 늘어난다 (from·to는 시작 칸과 지금 칸) */
type Pick = { day: number; from: number; to: number }

const toRange = ({ day, from, to }: Pick): TimeRange => ({
  dayOfWeek: day,
  startHour: Math.min(from, to),
  endHour: Math.max(from, to) + 1,
})

/** 팀 겹침: 진할수록 많이 겹친다. 칸에 올리면 되는 사람이 보이고, 팀장은 칸을 끌어서 모임 시간을 고른다.
 * 빈 칸에서 끌면 정해진 모임 앞에서 멈추고, 정해진 모임에서 시작하면 (한 칸을 눌러도) 삭제로 본다 */
function TeamOverlapCard({
  members,
  meetings,
  onPick,
}: {
  members: MemberAvailability[]
  meetings: Meeting[]
  onPick: ((range: TimeRange) => void) | null
}) {
  const total = members.length
  const submitted = members.filter((m) => m.slots !== null).length
  const [pick, setPick] = useState<Pick | null>(null)
  const range = pick && toRange(pick)
  const deleting = range ? meetings.filter((m) => isInside(m, range)) : []

  // 칸 밖에서 마우스를 떼도 고르기를 끝낸다
  useEffect(() => {
    if (!pick || !onPick) return
    const finish = () => {
      setPick(null)
      onPick(toRange(pick))
    }
    window.addEventListener('mouseup', finish)
    return () => window.removeEventListener('mouseup', finish)
  }, [pick, onPick])

  return (
    <Card withBorder radius="md" padding="lg">
      <Stack gap="md">
        <div>
          <Title order={4}>팀 겹침</Title>
          <Text size="sm" c={deleting.length > 0 ? 'red.7' : range ? 'blue.7' : 'dimmed'} fw={range ? 700 : undefined}>
            {deleting.length > 0 && `${formatRange(deleting[0].dayOfWeek, deleting[0].startHour, deleting[0].endHour)} 모임 삭제`}
            {deleting.length === 0 &&
              range &&
              `${formatRange(range.dayOfWeek, range.startHour, range.endHour)} · ${splitMembers(members, range).available.length}명 가능`}
            {!range &&
              `${total}명 중 ${submitted}명 입력 완료${onPick ? ' · 빈 칸을 끌면 모임 추가, 정해진 모임을 끌면 삭제' : ' · 진할수록 많이 겹쳐요'}`}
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
                const isMeeting = meetings.some((m) => m.dayOfWeek === day && m.startHour <= hour && hour < m.endHour)
                const isDeleting = deleting.some((m) => m.dayOfWeek === day && m.startHour <= hour && hour < m.endHour)
                const isPicked = range?.dayOfWeek === day && range.startHour <= hour && hour < range.endHour
                return (
                  <Tooltip
                    key={dayLabel}
                    withArrow
                    color="dark"
                    disabled={available.length === 0 || pick !== null}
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
                    <Box
                      h={CELL_HEIGHT}
                      style={{
                        borderRadius: 4,
                        background: HEAT[level],
                        cursor: onPick ? 'pointer' : undefined,
                        ...(isMeeting ? MEETING : undefined),
                        ...(isDeleting ? DELETING : isPicked ? PICKED : undefined),
                      }}
                      onMouseDown={(event) => {
                        if (!onPick || event.button !== 0) return
                        event.preventDefault()
                        setPick({ day, from: hour, to: hour })
                      }}
                      onMouseEnter={() => {
                        if (!pick) return
                        const to = dragLimit(meetings, pick.day, pick.from, hour)
                        if (to !== pick.to) setPick({ ...pick, to })
                      }}
                    />
                  </Tooltip>
                )
              })}
            </Box>
          ))}
        </Box>

        <Group justify="space-between">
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
          {meetings.length > 0 && <Legend items={[{ label: '정해진 모임', style: MEETING }]} />}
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

/** 추천 모임 시간. 팀장이 누르면 참여 명단과 적용 시점을 확인하는 창이 뜬다 */
function RecommendationCard({
  workspace,
  members,
  onPick,
}: {
  workspace: Workspace
  members: MemberAvailability[]
  onPick: (range: TimeRange) => void
}) {
  const recommendations = recommendMeetingTimes(members)
  const { leader } = workspace
  const meetings = upcoming(workspace.meetings)

  const isChosen = (rec: Recommendation) =>
    meetings.some((m) => isInside(m, rec)) // 이어서 길어진 모임(18~22시) 안의 추천도 정해진 시간이다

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
            {leader ? '누르면 모임으로 정하고, 정해진 모임을 다시 누르면 삭제해요' : '팀장이 정한 시간이 한눈에 보기에 보여요'}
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
                  disabled={!leader}
                  onClick={() => onPick(rec)}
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
                          ✓ 정해진 모임{leader && ' · 누르면 삭제'}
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
      </Stack>
    </Card>
  )
}

export function ScheduleTab({ workspace }: { workspace: Workspace }) {
  const projectId = workspace.project.id
  const [range, setRange] = useState<TimeRange | null>(null) // 모임으로 정하려고 고른 시간
  const [deleting, setDeleting] = useState<Meeting[]>([]) // 삭제하려고 고른 모임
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
  const meetings = upcoming(workspace.meetings)
  // 정해진 모임을 다시 고르면 삭제, 아니면 추가
  const pickRange = (picked: TimeRange) => {
    const inside = meetings.filter((m) => isInside(m, picked))
    if (inside.length > 0) setDeleting(inside)
    else setRange(picked)
  }
  const mine = members.find((m) => m.userId === workspace.myUserId)?.slots ?? null

  return (
    <Stack gap="lg">
      <SimpleGrid cols={2} spacing="lg">
        <MyAvailabilityCard projectId={projectId} saved={mine} />
        <TeamOverlapCard members={members} meetings={meetings} onPick={workspace.leader ? pickRange : null} />
      </SimpleGrid>
      <RecommendationCard workspace={workspace} members={members} onPick={pickRange} />
      <MeetingListCard workspace={workspace} onDelete={setDeleting} />
      {deleting.length > 0 && (
        <DeleteMeetingModal projectId={projectId} meetings={deleting} onClose={() => setDeleting([])} />
      )}
      {range && <MeetingModal workspace={workspace} members={members} range={range} onClose={() => setRange(null)} />}
    </Stack>
  )
}
