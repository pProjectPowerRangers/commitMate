import { Button, Card, Group, Modal, Stack, Text } from '@mantine/core'
import { notifications } from '@mantine/notifications'
import { useMutation, useQuery } from '@tanstack/react-query'
import { ANONYMOUS, loadTossPayments } from '@tosspayments/tosspayments-sdk'
import { useState } from 'react'
import { createPaymentOrder, recordPaymentFail, type PaymentOrder } from '../../api/payments'
import { fetchProject } from '../../api/projects'

/** 토스 클라이언트 키 (로컬: .env.local, 배포: 빌드 인자). 비어 있으면 결제 버튼을 끈다 */
const TOSS_CLIENT_KEY: string = import.meta.env.VITE_TOSS_CLIENT_KEY ?? ''

/** 토스 SDK가 던진 에러의 code (예: USER_CANCEL). 모양이 다르면 null */
function tossErrorCode(error: unknown): string | null {
  if (typeof error === 'object' && error !== null && 'code' in error) return String(error.code)
  return null
}

/**
 * 토스 결제창을 연다. 결제가 끝나면 successUrl·failUrl로 페이지가 바뀐다.
 * 그래서 이 함수가 에러로 돌아오는 건 PC에서 창을 닫았거나(USER_CANCEL) 결제창을 못 띄운 경우다.
 */
async function openPaymentWindow(order: PaymentOrder, projectId: number) {
  const tossPayments = await loadTossPayments(TOSS_CLIENT_KEY)
  const payment = tossPayments.payment({ customerKey: ANONYMOUS }) // 카드 저장(빌링)을 안 써서 비회원 키
  await payment.requestPayment({
    method: 'CARD',
    amount: { currency: 'KRW', value: order.amount }, // 서버가 정한 금액 그대로
    orderId: order.orderId,
    orderName: order.orderName,
    // 결과 화면에서 공고로 돌아가려고 projectId를 붙인다. 토스는 그 뒤에 &paymentKey=... 등을 이어 붙인다
    successUrl: `${window.location.origin}/payments/success?projectId=${projectId}`,
    failUrl: `${window.location.origin}/payments/fail?projectId=${projectId}`,
  })
}

/** 프로젝트 관리 화면의 "상단 노출" 카드 (A-8). 버튼 → 주문 → 확인 창 → 토스 결제창 */
export function BoostCard({ projectId }: { projectId: number }) {
  const { data: project } = useQuery({
    queryKey: ['projects', projectId], // 상세 화면과 같은 키 → 캐시를 나눠 쓴다
    queryFn: ({ signal }) => fetchProject(projectId, signal),
  })
  const [order, setOrder] = useState<PaymentOrder | null>(null) // 값이 있으면 확인 창이 열린다
  const [opening, setOpening] = useState(false) // 결제창을 띄우는 중

  // 실패(PAY_001 팀장 아님, PAY_005 모집 중 아님)는 공통 토스트가 서버 문구로 보여 준다
  const createOrder = useMutation({
    mutationFn: () => createPaymentOrder(projectId),
    onSuccess: setOrder,
  })

  async function pay(target: PaymentOrder) {
    setOpening(true)
    try {
      await openPaymentWindow(target, projectId)
    } catch (error) {
      const code = tossErrorCode(error)
      // 기록에 실패해도 주문이 READY로 남을 뿐이라(결제 내역에 안 보임) 화면은 그대로 진행한다
      await recordPaymentFail(target.orderId, code).catch(() => undefined)
      setOrder(null)
      if (code === 'USER_CANCEL') {
        notifications.show({ color: 'gray', title: '결제를 취소했어요', message: '돈은 나가지 않았어요.' })
      } else {
        notifications.show({
          color: 'red',
          title: '결제창을 열지 못했어요',
          message: error instanceof Error ? error.message : '잠시 후 다시 시도해 주세요.',
        })
      }
    } finally {
      setOpening(false)
    }
  }

  if (!project) return null // 불러오는 중·실패는 아래 탭들이 따로 보여 주므로 카드만 숨긴다

  const disabledReason = !TOSS_CLIENT_KEY
    ? '결제 설정(VITE_TOSS_CLIENT_KEY)이 비어 있어요.'
    : project.status !== 'RECRUITING'
      ? '모집 중인 공고만 상단 노출할 수 있어요.'
      : null

  return (
    <Card withBorder radius="md" padding="md">
      <Group justify="space-between" wrap="nowrap">
        <Stack gap={2}>
          <Text fw={600}>공고 상단 노출</Text>
          <Text size="sm" c="dimmed">
            {disabledReason ?? '결제하면 프로젝트 목록 맨 위에 "상단 노출" 배지와 함께 보여요.'}
          </Text>
        </Stack>
        {/* 관리 화면의 주된 일은 지원자 검토라서 결제 버튼은 연하게 둔다 */}
        <Button
          variant="light"
          disabled={disabledReason !== null}
          loading={createOrder.isPending}
          onClick={() => createOrder.mutate()}
        >
          상단 노출하기
        </Button>
      </Group>

      {/* 결제창을 띄우는 동안에는 닫지 못하게 한다 (닫으면 order가 사라져 실패 기록을 못 남김) */}
      <Modal
        opened={order !== null}
        onClose={() => setOrder(null)}
        title="상단 노출을 결제할까요?"
        centered
        closeOnClickOutside={!opening}
        closeOnEscape={!opening}
        withCloseButton={!opening}
      >
        {order && (
          <Stack gap="md">
            <Text size="sm">
              <b>{order.orderName}</b> · {order.amount.toLocaleString()}원
            </Text>
            <Text size="sm" c="dimmed">
              이미 상단 노출 중이면 남은 기간 뒤에 이어 붙어요. 모집이 마감되면 상단 노출도 끝나고, 결제 금액은
              돌려드리지 않아요.
            </Text>
            <Group justify="flex-end">
              <Button variant="default" disabled={opening} onClick={() => setOrder(null)}>
                그만두기
              </Button>
              <Button loading={opening} onClick={() => void pay(order)}>
                결제하기
              </Button>
            </Group>
          </Stack>
        )}
      </Modal>
    </Card>
  )
}