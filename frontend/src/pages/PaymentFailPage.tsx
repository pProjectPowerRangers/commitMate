import { Button, Center, Group, Stack, Text, Title } from '@mantine/core'
import { useEffect, useRef } from 'react'
import { Link, useSearchParams } from 'react-router'
import { recordPaymentFail } from '../api/payments'

const TOSS_REDIRECT_CANCEL_CODE = 'PAY_PROCESS_CANCELED' // 결제창에서 사용자가 취소함 (서버 PaymentService와 같은 값)

/**
 * 토스 결제창에서 실패·취소하고 돌아오는 화면 (A-8, 주로 모바일. PC에서 창을 닫으면 BoostCard가 처리한다).
 * failUrl 쿼리: code, message, orderId (토스) + projectId (BoostCard가 붙임)
 */
export default function PaymentFailPage() {
  const [params] = useSearchParams()
  const code = params.get('code')
  const message = params.get('message') // React가 글자로만 그려서 쿼리에 태그가 있어도 실행되지 않는다
  const orderId = params.get('orderId')
  const projectId = params.get('projectId')
  const canceled = code === TOSS_REDIRECT_CANCEL_CODE

  // 주문을 CANCELED·FAILED로 기록한다. 실패해도 주문이 READY로 남아 결제 내역에 안 보일 뿐이라 화면은 그대로 둔다
  const recorded = useRef(false)
  useEffect(() => {
    if (recorded.current || !orderId) return
    recorded.current = true
    void recordPaymentFail(orderId, code).catch(() => undefined)
  }, [orderId, code])

  return (
    <Center mih={320}>
      <Stack align="center" gap="sm" maw={420}>
        <Title order={3}>{canceled ? '결제를 취소했어요' : '결제하지 못했어요'}</Title>
        <Text c="dimmed" ta="center">
          {canceled ? '돈은 나가지 않았어요.' : (message ?? '잠시 후 다시 시도해 주세요.')}
        </Text>
        <Group mt="sm">
          <Button component={Link} to={projectId ? `/projects/${projectId}/manage` : '/'}>
            관리 화면으로
          </Button>
        </Group>
      </Stack>
    </Center>
  )
}