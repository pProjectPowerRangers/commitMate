// 승인·거절 버튼 + 확인 창. 승인은 팀원이 바로 추가되고 거절은 다시 지원할 수 없어서, 누르기 전에 한 번 더 묻는다.
import { Button, Group, Modal, Text, Tooltip } from '@mantine/core'
import { useState } from 'react'
import { useDecideApplication } from '../queries'
import type { DecisionAction } from '../types'

type Props = {
  projectId: number
  applicationId: number
  nickname: string
  roleName: string
  /** 지원한 역할의 정원이 이미 찼으면 true → 승인 버튼을 끈다 (눌러도 서버가 409 PROJECT_008로 막음). 거절은 그대로 가능 */
  roleFull?: boolean
  /** 처리가 끝나면 부르는 함수 (예: 상세 창 닫기) */
  onDone?: () => void   // ?는 안 넘겨도 되는 값이라는 뜻
}

const CONFIRM_TEXT: Record<DecisionAction, { title: string; body: string; button: string; color: string }> = {  // 승인용과 거절용 확인 창 문구를 표로 모아둠
  approve: {
    title: '지원을 승인할까요?',
    body: '승인하면 바로 팀원으로 추가돼요. 모든 역할 정원이 차면 모집이 마감되고, 검토 중인 다른 지원은 자동으로 거절돼요.',
    button: '승인',
    color: 'teal',
  },
  reject: {
    title: '지원을 거절할까요?',
    body: '거절한 사람은 이 프로젝트에 다시 지원할 수 없어요.',
    button: '거절',
    color: 'red',
  },
} // Record<'approve' | 'reject', ...>라서 둘 중 하나라도 빠지면 TypeScript가 에러를 냄

export function DecisionButtons({ projectId, applicationId, nickname, roleName, roleFull = false, onDone }: Props) {
  const decide = useDecideApplication(projectId)
  // 확인 창에 띄울 동작. null이면 창 닫힘
  const [pending, setPending] = useState<DecisionAction | null>(null)   // 지금 어떤 확인 창이 떠 있는지를 기억함
  const text = pending ? CONFIRM_TEXT[pending] : null

  const confirm = () => {
    if (!pending) return
    decide.mutate(
      { applicationId, action: pending },
      // 성공·실패 모두 창을 닫는다 (실패 안내는 공통 토스트)
      { onSettled: () => setPending(null), onSuccess: () => onDone?.() },   // 성공했으면 onDone을 부름. ?.()는 onDone이 있을 때만 부른다는 뜻.
    )
  }

  return (
      // 이 안의 클릭이 카드 onClick(서랍 열기)까지 퍼지지 않게 막음 (stopPropagation)
      // Modal은 화면 맨 위(portal)에 그려지지만 React는 코드상 부모(카드)로 클릭을 전달함
      // → 버튼에만 막으면 확인 창 "승인" 누를 때 서랍도 열리는 버그. 그래서 버튼+Modal을 같이 감쌈 (지우지 말 것)
    <div onClick={(e) => e.stopPropagation()}>
      <Group gap="xs" wrap="nowrap">
        {/* 꺼진 버튼은 마우스 이벤트가 없어서 Tooltip이 안 뜬다 → span으로 한 번 감쌈 */}
        <Tooltip label="이 역할은 정원이 찼어요 (거절은 할 수 있어요)" disabled={!roleFull} withArrow>
          <span>
            <Button size="xs" color="teal" disabled={roleFull} onClick={() => setPending('approve')}>
              승인
            </Button>
          </span>
        </Tooltip>
        <Button size="xs" variant="default" onClick={() => setPending('reject')}>
          거절
        </Button>
      </Group>

      <Modal
        opened={pending !== null}
        onClose={() => !decide.isPending && setPending(null)}   // 바깥 회색 부분이나 X를 누르면 닫힘
        title={text?.title}   // ?.는 text가 null이면 에러 대신 undefined를 준다는 뜻. (창이 닫혀 있을 때는 text가 null이기 때문에 필요)
        centered
      >
        <Text size="sm" mb="xs">
          <b>{nickname}</b> · {roleName}
        </Text>
        <Text size="sm" c="dimmed">
          {text?.body}
        </Text>
        <Group justify="flex-end" mt="lg">
          <Button variant="default" onClick={() => setPending(null)} disabled={decide.isPending}>
            취소
          </Button>
          <Button color={text?.color} onClick={confirm} loading={decide.isPending}>
            {text?.button}
          </Button>
        </Group>
      </Modal>
    </div>
  )
}
