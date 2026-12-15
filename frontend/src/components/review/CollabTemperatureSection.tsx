// 프로필 보기의 "협업 온도" 칸 (B-8, 상세 설계 4장 "프로필에 보여주는 것").
// 온도(숫자 + 색 막대), 받은 칭찬 상위 3개와 횟수, 완료한 프로젝트 수.
// 평가가 3건 미만이면 "아직 협업 기록이 적어요" (신규 사용자를 나쁘게 보이지 않게).
// 아쉬움 횟수는 서버가 본인 프로필에만 내려 준다 (regrets !== null 이면 본인).
import { Badge, Group, Skeleton, Stack, Text } from '@mantine/core'
import { useQuery } from '@tanstack/react-query'
import { fetchTemperature } from '../../api/reviews'
import { TemperatureMeter } from './TemperatureMeter'

export function CollabTemperatureSection({ userId }: { userId: number }) {
  const { data, isPending, isError } = useQuery({
    queryKey: ['users', userId, 'temperature'],
    queryFn: ({ signal }) => fetchTemperature(userId, signal),
    // 온도를 못 불러와도 프로필 나머지는 보여야 해서 토스트 대신 이 칸에서만 안내한다
    meta: { handlesError: true },
  })

  if (isPending) return <Skeleton h={60} maw={360} />
  if (isError) {
    return (
      <Text c="dimmed" size="sm">
        협업 온도를 불러오지 못했어요
      </Text>
    )
  }

  return (
    <Stack gap="sm">
      <TemperatureMeter value={data.temperature} fewReviews={data.fewReviews} />
      <Text size="sm" c="dimmed">
        완료한 프로젝트 {data.completedProjectCount}개 · 받은 평가 {data.reviewCount}건
      </Text>

      {data.topPraises.length > 0 && (
        <Group gap={6}>
          {data.topPraises.map((praise) => (
            <Badge key={praise.code} variant="light" color="teal" tt="none" size="lg">
              {praise.label} · {praise.count}
            </Badge>
          ))}
        </Group>
      )}

      {data.regrets !== null && data.regrets.length > 0 && (
        <Stack gap={4}>
          <Text size="xs" c="dimmed">
            나만 보이는 아쉬움 (누가 줬는지는 알 수 없어요)
          </Text>
          <Group gap={6}>
            {data.regrets.map((regret) => (
              <Badge key={regret.code} variant="outline" color="gray" tt="none">
                {regret.label} · {regret.count}
              </Badge>
            ))}
          </Group>
        </Stack>
      )}
    </Stack>
  )
}
