import { Button, Group, Modal, Radio, Stack, Text } from '@mantine/core'
import { notifications } from '@mantine/notifications'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { removeMeeting, type Meeting } from '../../api/workspaces'
import { addDays } from '../../lib/calendar'
import { dateLabel } from '../../lib/meeting'
import { formatRange } from '../../lib/schedule'

type DeleteOption = { key: string; meeting: Meeting; skipDate: string | null; label: string; done: string }

/** 모임 하나에서 고를 수 있는 삭제 방법 */
function deleteOptions(meeting: Meeting): DeleteOption[] {
  const next = meeting.nextDate ?? meeting.startsOn
  const day = dateLabel(next)
  // 한 번만 하는 모임이거나 마지막 모임이면 하루 삭제 = 전부 삭제
  if (meeting.endsOn === next) {
    return [{ key: `${meeting.id}-day`, meeting, skipDate: next, label: `${day} 모임 삭제`, done: `${day} 모임을 삭제했어요` }]
  }
  return [
    {
      key: `${meeting.id}-day`,
      meeting,
      skipDate: next,
      label: `${day} 하루만 삭제`,
      // 표는 매주 반복을 보여 줘서 테두리가 남는다 → 삭제됐다는 것과 언제 다시 모이는지를 알려 준다
      done: `${day} 모임만 삭제했어요. ${dateLabel(addDays(next, 7))}부터 다시 모여요`,
    },
    { key: `${meeting.id}-all`, meeting, skipDate: null, label: `${day}부터 모두 삭제`, done: `${day}부터 모임을 모두 삭제했어요` },
  ]
}

/** 정해진 모임을 삭제하는 창 (팀장만). 시간이 바뀌는 중이면 같은 칸에 모임이 둘일 수 있다 */
export function DeleteMeetingModal({
  projectId,
  meetings,
  onClose,
}: {
  projectId: number
  meetings: Meeting[]
  onClose: () => void
}) {
  const queryClient = useQueryClient()
  const options = meetings.flatMap(deleteOptions)
  // 하루만인지 앞으로 계속인지는 직접 고르게 비워 둔다 (잘못 삭제하지 않게). 방법이 하나면 골라 둔다
  const [picked, setPicked] = useState<string | null>(options.length === 1 ? options[0].key : null)
  const option = options.find((o) => o.key === picked)

  const remove = useMutation({
    mutationFn: ({ meeting, skipDate }: DeleteOption) => removeMeeting(projectId, meeting.id, skipDate),
    onSuccess: (_, { done }) => {
      notifications.show({ color: 'teal', message: done })
      onClose()
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['workspaces'] }),
  })

  return (
    <Modal opened onClose={onClose} title={<Text fw={700}>모임 삭제하기</Text>} size="md" centered>
      <Stack gap="lg">
        <Radio.Group value={picked} onChange={setPicked} aria-label="삭제 방법">
          <Stack gap="lg">
            {meetings.map((m) => (
              <Stack key={m.id} gap="xs">
                <Text fw={700} fz="xl">
                  {formatRange(m.dayOfWeek, m.startHour, m.endHour)}
                </Text>
                {options
                  .filter((o) => o.meeting.id === m.id)
                  .map((o) => (
                    <Radio key={o.key} value={o.key} color="red" label={o.label} />
                  ))}
              </Stack>
            ))}
          </Stack>
        </Radio.Group>
        <Group justify="flex-end" gap="xs">
          <Button variant="default" onClick={onClose}>
            닫기
          </Button>
          <Button color="red" disabled={!option} loading={remove.isPending} onClick={() => option && remove.mutate(option)}>
            모임 삭제하기
          </Button>
        </Group>
      </Stack>
    </Modal>
  )
}
