import { Badge, Button, Card, Center, Group, Stack, Text } from '@mantine/core'
import { useQuery } from '@tanstack/react-query'
import { fetchMyPayments, type PaymentHistoryItem, type PaymentStatus } from '../../api/payments'
import { PageLoader } from '../../components/PageLoader'
import { shortDate } from '../../lib/date'

const PAYMENT_STATUS: Record<PaymentStatus, { label: string; color: string }> = {
  READY: { label: '결제 전', color: 'gray' }, // 서버가 목록에서 빼지만 Record를 다 채우려고 둔다
  IN_PROGRESS: { label: '확인 중', color: 'yellow' },
  DONE: { label: '완료', color: 'teal' },
  FAILED: { label: '실패', color: 'red' },
  CANCELED: { label: '취소', color: 'gray' },
}

/** "2026-12-15T00:50:12.123" → "12.15 00:50" (서버가 서울 시각을 오프셋 없이 준다) */
function dateTimeOf(value: string) {
  return `${shortDate(value.slice(0, 10))} ${value.slice(11, 16)}`
}

function PaymentRow({ item }: { item: PaymentHistoryItem }) {
  const status = PAYMENT_STATUS[item.status]
  return (
    <Card withBorder radius="md" padding="md">
      <Group justify="space-between" wrap="nowrap">
        <Stack gap={4} style={{ minWidth: 0 }}>
          {/* 공고가 삭제됐으면 서버가 "삭제된 공고"를 준다. 그래서 링크 없이 글자만 보여 준다 */}
          <Text fw={600} truncate>
            {item.projectTitle}
          </Text>
          <Text size="sm" c="dimmed">
            상단 노출 · {item.amount.toLocaleString()}원 · {dateTimeOf(item.approvedAt ?? item.createdAt)}
          </Text>
          {item.status === 'IN_PROGRESS' && (
            <Text size="sm" c="dimmed">
              결제사 응답을 확인하고 있어요. 계속 이 상태면 팀에 알려 주세요.
            </Text>
          )}
        </Stack>
        <Badge size="lg" color={status.color} variant={item.status === 'DONE' ? 'filled' : 'light'}>
          {status.label}
        </Badge>
      </Group>
    </Card>
  )
}

/** 마이페이지 "결제 내역" 탭 (A-8). 상단 노출 결제의 완료·실패·취소 (주문만 만든 READY는 서버가 뺀다) */
export function PaymentHistory() {
  const payments = useQuery({
    queryKey: ['me', 'payments'],
    queryFn: ({ signal }) => fetchMyPayments(signal),
    meta: { handlesError: true }, // 실패는 아래에서 직접 보여 준다 (다른 탭과 같은 방식)
  })

  if (payments.isPending) return <PageLoader />

  if (payments.isError) {
    return (
      <Center h={200}>
        <Stack align="center" gap="xs">
          <Text fw={600}>결제 내역을 불러오지 못했어요</Text>
          <Text c="dimmed" size="sm">
            {payments.error.message}
          </Text>
          <Button variant="light" loading={payments.isFetching} onClick={() => void payments.refetch()}>
            다시 시도
          </Button>
        </Stack>
      </Center>
    )
  }

  if (payments.data.length === 0) {
    return (
      <Center h={200}>
        <Stack align="center" gap="xs">
          <Text fw={600}>아직 결제한 내역이 없어요</Text>
          <Text c="dimmed" size="sm">
            내가 만든 프로젝트의 관리 화면에서 공고를 목록 맨 위에 노출할 수 있어요.
          </Text>
        </Stack>
      </Center>
    )
  }

  return (
    <Stack gap="sm">
      {payments.data.map((item) => (
        <PaymentRow key={item.orderId} item={item} />
      ))}
    </Stack>
  )
}