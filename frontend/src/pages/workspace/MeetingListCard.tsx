import { Badge, Button, Card, Group, Stack, Text, Title } from '@mantine/core'
import type { Meeting, Workspace } from '../../api/workspaces'
import { dateLabel, repeatLabel, upcoming, weeklyOf } from '../../lib/meeting'
import { formatRange } from '../../lib/schedule'

/** 정해진 모임 목록. 팀장은 여기서도 삭제할 수 있다. 지난 모임은 달력에 그대로 남는다 */
export function MeetingListCard({
  workspace,
  onDelete,
}: {
  workspace: Workspace
  onDelete: (meetings: Meeting[]) => void
}) {
  const { leader, members, attendance } = workspace
  const meetings = upcoming(workspace.meetings)
  const weeklyCount = weeklyOf(workspace.meetings).length

  return (
    <Card withBorder radius="md" padding="lg">
      <Stack gap="md">
        <Group gap="xs">
          <Title order={4}>정해진 모임</Title>
          {weeklyCount > 0 && (
            <Badge variant="light" color="teal" tt="none" size="lg">
              주 {weeklyCount}회
            </Badge>
          )}
        </Group>
        {meetings.length === 0 && (
          <Text size="sm" c="dimmed">
            {leader
              ? '아직 정한 모임이 없어요. 팀 겹침 표를 끌거나 추천 모임 시간을 눌러 정해 주세요.'
              : '팀장이 아직 모임 시간을 정하지 않았어요.'}
          </Text>
        )}
        {meetings.map((m) => (
          <Group key={m.id} justify="space-between" wrap="nowrap">
            <Group gap="sm">
              <Text fw={700}>{formatRange(m.dayOfWeek, m.startHour, m.endHour)}</Text>
              <Badge variant="light" color={m.endsOn === null ? 'teal' : 'orange'} tt="none">
                {repeatLabel(m, attendance.today)}
              </Badge>
              <Text size="sm" c="dimmed">
                {m.attendeeIds.length}/{members.length}명 가능
                {m.nextDate && ` · 다음 모임 ${dateLabel(m.nextDate)}`}
              </Text>
            </Group>
            {leader && (
              <Button variant="default" size="xs" onClick={() => onDelete([m])}>
                모임 삭제
              </Button>
            )}
          </Group>
        ))}
      </Stack>
    </Card>
  )
}
