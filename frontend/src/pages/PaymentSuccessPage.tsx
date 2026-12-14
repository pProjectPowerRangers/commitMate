import { Button, Center, Group, Loader, Stack, Text, Title } from '@mantine/core'
import { useMutation } from '@tanstack/react-query'
import { useEffect, useMemo, useRef, type ReactNode } from 'react'
import { Link, useSearchParams } from 'react-router'
import { confirmPayment } from '../api/payments'

/** "2026-12-22T14:00:00" → "12월 22일 14:00" (서버가 서울 시각을 오프셋 없이 준다) */
function boostEndLabel(value: string) {
  const [date, time] = value.split('T')
  const [, month, day] = date.split('-')
  return `${Number(month)}월 ${Number(day)}일 ${time.slice(0, 5)}`
}

/** 결과 화면 공통 틀: 제목 + 설명 + 버튼들 */
function Result({ title, children, actions }: { title: string; children: ReactNode; actions?: ReactNode }) {
  return (
    <Center mih={320}>
      <Stack align="center" gap="sm" maw={420}>
        <Title order={3}>{title}</Title>
        <Text c="dimmed" ta="center">
          {children}
        </Text>
        {actions && <Group mt="sm">{actions}</Group>}
      </Stack>
    </Center>
  )
}

/**
 * 토스 결제창에서 성공하고 돌아오는 화면 (A-8).
 * successUrl 쿼리: paymentKey, orderId, amount (토스) + projectId (BoostCard가 붙임)
 * 승인 API는 한 번만 부른다. 새로고침으로 다시 오면 서버가 이미 DONE인 주문에 같은 성공 응답을 준다 (멱등)
 */
export default function PaymentSuccessPage() {
  const [params] = useSearchParams()
  const paymentKey = params.get('paymentKey')
  const orderId = params.get('orderId')
  const amount = Number(params.get('amount')) // 쿼리는 문자열이라 숫자로 바꾼다. 금액 검사는 서버가 주문 금액과 비교해서 한다
  const projectId = params.get('projectId') // 실패했을 때 돌아갈 곳. 어느 공고를 올릴지는 서버가 주문에 저장된 값으로 정한다
  // useMemo: URL 값이 같으면 같은 객체를 돌려준다. 그냥 만들면 렌더마다 새 객체라 아래 effect가 매번 다시 실행된다
  const request = useMemo(
    () => (paymentKey && orderId && Number.isInteger(amount) && amount > 0 ? { paymentKey, orderId, amount } : null),
    [paymentKey, orderId, amount],
  )
  const confirm = useMutation({
    mutationFn: confirmPayment,
    meta: { handlesError: true }, // 결과를 이 화면이 직접 보여 준다 (공통 토스트와 겹치지 않게)
  })

  // StrictMode(개발 모드)는 effect를 두 번 실행한다. 승인 요청이 동시에 두 번 가면 두 번째가 409 PAY_004를 받고,
  // useMutation은 마지막 요청의 결과를 보여 줘서 "돈은 나갔는데 실패 화면"이 된다. ref는 두 번째 실행에도 남아 있어 한 번만 보낸다
  const started = useRef(false)
  const { mutate } = confirm // useMutation의 mutate는 렌더가 바뀌어도 같은 함수다
  useEffect(() => {
    if (started.current) return
    started.current = true
    if (request) mutate(request)
  }, [request, mutate])

  if (!request) {
    return (
      <Result title="결제 정보를 찾을 수 없어요" actions={<Button component={Link} to="/">홈으로</Button>}>
        결제창을 거치지 않고 이 주소로 들어왔어요.
      </Result>
    )
  }

  if (confirm.isError) {
    const backTo = projectId ? `/projects/${projectId}/manage` : '/'
    const actions = (
      <>
        <Button component={Link} to="/mypage" variant="default">
          결제 내역 보기
        </Button>
        <Button component={Link} to={backTo}>
          관리 화면으로
        </Button>
      </>
    )
    // 같은 주문의 다른 승인 요청이 처리 중 → 실패가 아니다. 결과는 결제 내역에서 확인하게 한다
    if (confirm.error.code === 'PAY_004') {
      return (
        <Result title="결제를 처리하고 있어요" actions={actions}>
          같은 결제를 이미 확인하고 있어요. 잠시 후 마이페이지 결제 내역에서 결과를 확인해 주세요.
        </Result>
      )
    }
    return (
      <Result title="결제를 완료하지 못했어요" actions={actions}>
        {confirm.error.message}
      </Result>
    )
  }

  if (!confirm.isSuccess) {
    return (
      <Center mih={320}>
        <Stack align="center" gap="sm">
          <Loader />
          <Text c="dimmed">결제를 확인하고 있어요. 창을 닫지 마세요.</Text>
        </Stack>
      </Center>
    )
  }

  const result = confirm.data
  return (
    <Result
      title="상단 노출을 시작했어요"
      actions={
        <>
          <Button component={Link} to={`/projects/${result.projectId}/manage`} variant="default">
            관리 화면으로
          </Button>
          <Button component={Link} to={`/projects/${result.projectId}`}>
            공고 보기
          </Button>
        </>
      }
    >
      {boostEndLabel(result.boostedUntil)}까지 프로젝트 목록 맨 위에 보여요. 모집이 마감되면 상단 노출도 끝나요.
    </Result>
  )
}