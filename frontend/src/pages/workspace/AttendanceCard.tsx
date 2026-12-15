import { Badge, Button, Card, Collapse, Group, Stack, Table, Text, Title } from '@mantine/core'
import { useDisclosure } from '@mantine/hooks'
import { notifications } from '@mantine/notifications'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { checkIn, workspaceKeys, type Workspace } from '../../api/workspaces'
import { DAY_LABELS } from '../../lib/schedule'

/** "2026-12-14" + n일 → "2026-12-15" (시간대 영향 없이 날짜만 더한다) */
function addDays(date: string, days: number) {
  const [y, m, d] = date.split('-').map(Number)
  const next = new Date(Date.UTC(y, m - 1, d + days))
  return next.toISOString().slice(0, 10)
}

const dayOfMonth = (date: string) => Number(date.slice(8, 10))
const timeOf = (isoDateTime: string) => isoDateTime.slice(11, 16)

/** 한눈에 보기 오른쪽 칸: 오늘 체크인 한 줄 + 펼치면 이번 주 출석표 */
export function AttendanceCard({ workspace }: { workspace: Workspace }) {
  const queryClient = useQueryClient()
  const [weekOpened, { toggle: toggleWeek }] = useDisclosure(false)
  const { attendance, members, myUserId, project } = workspace
  const days = Array.from({ length: 7 }, (_, i) => addDays(attendance.weekStart, i))
  const elapsed = days.filter((day) => day <= attendance.today).length

  const checked = new Set(attendance.records.map((r) => `${r.userId}:${r.date}`))
  const todayRecords = attendance.records.filter((r) => r.date === attendance.today)
  const nameOf = new Map(members.map((m) => [m.userId, m.name]))
  const checkedInToday = checked.has(`${myUserId}:${attendance.today}`)

  const check = useMutation({
    mutationFn: () => checkIn(project.id),
    onSuccess: () => notifications.show({ color: 'teal', message: '오늘 체크인했어요' }),
    onSettled: () => queryClient.invalidateQueries({ queryKey: workspaceKeys.detail(project.id) }),
  })

  return (
    <Card withBorder radius="md" padding="lg" h="100%">
      <Stack gap="md">
        <Group justify="space-between" align="center">
          <Title order={4}>출석</Title>
          <Button
            color="teal"
            size="xs"
            loading={check.isPending}
            disabled={checkedInToday}
            onClick={() => check.mutate()}
          >
            {checkedInToday ? '✓ 오늘 체크인 완료' : '✓ 오늘 체크인'}
          </Button>
        </Group>

        <Stack gap={6}>
          <Text fw={700} size="sm">
            오늘({Number(attendance.today.slice(5, 7))}/{dayOfMonth(attendance.today)}) 체크인 {todayRecords.length}/
            {members.length}
          </Text>
          {todayRecords.length === 0 ? (
            <Text size="sm" c="dimmed">
              아직 아무도 체크인하지 않았어요.
            </Text>
          ) : (
            <Group gap={6}>
              {todayRecords.map((record) => (
                <Badge key={record.userId} variant="light" color="teal" tt="none" size="lg">
                  {nameOf.get(record.userId) ?? '알 수 없음'} {timeOf(record.checkedAt)}
                </Badge>
              ))}
            </Group>
          )}
        </Stack>

        <Button variant="subtle" color="gray" size="xs" onClick={toggleWeek} style={{ alignSelf: 'flex-start' }}>
          {weekOpened ? '이번 주 접기 ▴' : '이번 주 보기 ▾'}
        </Button>

        {/* Mantine 9부터 열림 상태 prop 이름이 in → expanded */}
        <Collapse expanded={weekOpened}>
          <Table verticalSpacing={8} horizontalSpacing={6} style={{ whiteSpace: 'nowrap' }}>
            <Table.Thead>
              <Table.Tr>
                <Table.Th c="dimmed" fw={500}>
                  팀원
                </Table.Th>
                {days.map((day, i) => (
                  <Table.Th
                    key={day}
                    ta="center"
                    c={day === attendance.today ? undefined : 'dimmed'}
                    fw={day === attendance.today ? 700 : 500}
                    bg={day === attendance.today ? 'gray.1' : undefined}
                  >
                    {DAY_LABELS[i]} {dayOfMonth(day)}
                  </Table.Th>
                ))}
                <Table.Th ta="right" c="dimmed" fw={500}>
                  출석
                </Table.Th>
              </Table.Tr>
            </Table.Thead>
            <Table.Tbody>
              {members.map((member) => {
                const count = days.filter((day) => checked.has(`${member.userId}:${day}`)).length
                return (
                  <Table.Tr key={member.userId}>
                    <Table.Td>
                      <Group gap={6} wrap="nowrap">
                        <Text fw={700} size="sm">
                          {member.name}
                        </Text>
                        {member.leader && (
                          <Badge size="xs" variant="light" tt="none">
                            팀장
                          </Badge>
                        )}
                        {member.userId === myUserId && (
                          <Badge size="xs" variant="light" color="gray" tt="none">
                            나
                          </Badge>
                        )}
                      </Group>
                    </Table.Td>
                    {days.map((day) => (
                      <Table.Td key={day} ta="center" bg={day === attendance.today ? 'gray.1' : undefined}>
                        {checked.has(`${member.userId}:${day}`) ? (
                          <Text c="teal.6" fw={700}>
                            ✓
                          </Text>
                        ) : day <= attendance.today ? (
                          <Text c="gray.4">—</Text>
                        ) : (
                          <Text c="gray.3">·</Text>
                        )}
                      </Table.Td>
                    ))}
                    <Table.Td ta="right" fw={700}>
                      {count}/{elapsed}
                    </Table.Td>
                  </Table.Tr>
                )
              })}
            </Table.Tbody>
          </Table>
        </Collapse>
      </Stack>
    </Card>
  )
}