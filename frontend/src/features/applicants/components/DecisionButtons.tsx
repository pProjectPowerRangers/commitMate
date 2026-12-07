// 승인·거절 버튼 + 확인 창. 승인은 팀원이 바로 추가되고 거절은 다시 지원할 수 없어서, 누르기 전에 한 번 더 묻는다.
import { Button, Group, Modal, Text } from '@mantine/core'
import { useState } from 'react'
import { useDecideApplication } from '../queries'
import type { DecisionAction } from '../types'

type Props = {
  projectId: number
  applicationId: number
  nickname: string
  roleName: string
  /** 처리가 끝나면 부르는 함수 (예: 상세 창 닫기) */
  onDone?: () => void
}

const CONFIRM_TEXT: Record<DecisionAction, { title: string; body: string; button: string; color: string }> = {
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
}

export function DecisionButtons({ projectId, applicationId, nickname, roleName, onDone }: Props) {
  const decide = useDecideApplication(projectId)
  // 확인 창에 띄울 동작. null이면 창 닫힘
  const [pending, setPending] = useState<DecisionAction | null>(null)
  const text = pending ? CONFIRM_TEXT[pending] : null

  const confirm = () => {
    if (!pending) return
    decide.mutate(
      { applicationId, action: pending },
      // 성공·실패 모두 창을 닫는다 (실패 안내는 공통 토스트)
      { onSettled: () => setPending(null), onSuccess: () => onDone?.() },
    )
  }

  return (
    // 이 안의 클릭이 카드 클릭(상세 열기)으로 번지지 않게 막는다.
    // Modal은 화면 맨 위(portal)에 그려지지만 React 이벤트는 컴포넌트 트리를 따라 올라가서, 여기서 막아야 확인 창 클릭도 막힌다
    <div onClick={(e) => e.stopPropagation()}>
      <Group gap="xs" wrap="nowrap">
        <Button size="xs" color="teal" onClick={() => setPending('approve')}>
          승인
        </Button>
        <Button size="xs" variant="default" onClick={() => setPending('reject')}>
          거절
        </Button>
      </Group>

      <Modal
        opened={pending !== null}
        onClose={() => !decide.isPending && setPending(null)}
        title={text?.title}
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
