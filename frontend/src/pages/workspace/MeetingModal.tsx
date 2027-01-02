import { Badge, Box, Button, Group, Modal, Radio, Stack, Text } from '@mantine/core'
import { notifications } from '@mantine/notifications'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useState, type ReactNode } from 'react'
import { createMeeting, type MemberAvailability, type Workspace } from '../../api/workspaces'
import { dateLabel, seoulNow, splitMembers, startOptions, type TimeRange } from '../../lib/meeting'
import { formatRange } from '../../lib/schedule'

function MemberRow({ label, color, empty, children }: { label: string; color: string; empty: boolean; children: ReactNode }) {
  if (empty) return null
  return (
    <Group gap="xs" align="flex-start" wrap="nowrap">
      <Text size="sm" fw={700} c={color} w={92} style={{ flexShrink: 0, lineHeight: '26px' }}>
        {label}
      </Text>
      <Group gap={6}>{children}</Group>
    </Group>
  )
}

/** 고른 시간을 확정하기 전에 누가 되는지 보고, 언제부터 할지 정하는 창 (팀장만) */
export function MeetingModal({
  workspace,
  members,
  range,
  onClose,
}: {
  workspace: Workspace
  members: MemberAvailability[]
  range: TimeRange
  onClose: () => void
}) {
  const queryClient = useQueryClient()
  const [now] = useState(seoulNow)
  const [picked, setPicked] = useState<string | null>(null)

  const { options, defaultKey, metThisWeek } = startOptions(workspace.project, workspace.meetings, range, now)
  const option = options.find((o) => o.key === (picked ?? defaultKey)) ?? null
  const { available, unavailable, unknown } = splitMembers(members, range)
  const title = formatRange(range.dayOfWeek, range.startHour, range.endHour)

  const save = useMutation({
    mutationFn: (selected: NonNullable<typeof option>) =>
      createMeeting(workspace.project.id, {
        firstDate: selected.firstDate,
        startHour: range.startHour,
        endHour: range.endHour,
        weekly: selected.weekly,
      }),
    onSuccess: () => {
      notifications.show({ color: 'teal', message: '모임을 추가했어요' })
      onClose()
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['workspaces'] }),
  })

  return (
    <Modal opened onClose={onClose} title={<Text fw={700}>모임 시간 정하기</Text>} size="md" centered>
      <Stack gap="lg">
        <Box p="md" style={{ borderRadius: 8, background: 'var(--mantine-color-gray-0)' }}>
          <Stack gap="sm">
            <Text fw={700} fz="xl">
              {title}
            </Text>
            <MemberRow label={`가능 ${available.length}명`} color="teal.8" empty={available.length === 0}>
              {available.map((m) => (
                <Badge key={m.userId} variant="light" color="teal" tt="none" size="lg">
                  {m.name}
                </Badge>
              ))}
            </MemberRow>
            <MemberRow label={`불참 ${unavailable.length}명`} color="red.8" empty={unavailable.length === 0}>
              {unavailable.map((m) => (
                <Badge key={m.userId} variant="light" color="red" tt="none" size="lg">
                  {m.name}
                  {m.partial.length > 0 && ` · ${m.partial.join('·')}시만 가능`}
                </Badge>
              ))}
            </MemberRow>
            <MemberRow label={`미입력 ${unknown.length}명`} color="dimmed" empty={unknown.length === 0}>
              {unknown.map((m) => (
                <Badge key={m.userId} variant="outline" color="gray" tt="none" size="lg">
                  {m.name}
                </Badge>
              ))}
            </MemberRow>
          </Stack>
        </Box>

        <Radio.Group label="언제부터 적용할까요?" value={option?.key ?? null} onChange={setPicked}>
          <Stack gap="xs" mt="xs">
            {options.map((o) => (
              <Radio key={o.key} value={o.key} label={o.label} description={o.hint} disabled={o.disabled} />
            ))}
          </Stack>
        </Radio.Group>

        {option === null && (
          <Text size="sm" c="dimmed">
            고를 수 있는 날짜가 없어요. 겹치는 모임이 있으면 먼저 삭제해 주세요.
          </Text>
        )}
        {metThisWeek && option?.key === 'this' && (
          <Text size="sm" c="orange.8">
            이번 주는 {dateLabel(metThisWeek)}에 이미 모였어요. 이번 주에 한 번 더 모이게 돼요.
          </Text>
        )}

        <Group justify="flex-end" gap="xs">
          <Button variant="default" onClick={onClose}>
            닫기
          </Button>
          <Button disabled={option === null} loading={save.isPending} onClick={() => option && save.mutate(option)}>
            모임 추가
          </Button>
        </Group>
      </Stack>
    </Modal>
  )
}
