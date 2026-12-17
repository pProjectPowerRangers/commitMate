// 마이페이지 맨 위 "내 프로필 요약" 카드 (D-15).
// 남에게 보이는 내 프로필(이름·역할·전공·협업 온도·받은 칭찬)을 한눈에 보고, 프로필 상세로 넘어갈 수 있게 한다.
// 아쉬움은 본인에게만 내려오는 값이라도 요약에는 넣지 않는다 (프로필 상세에서만 보여 줌).
// 화면 폭 전체로 늘이면 왼쪽(이름)과 오른쪽(온도) 사이가 크게 비어서, 한 열로 모은다.
// 폭은 마이페이지 그리드 칸(반 폭)이 정하고, 옆의 평가 요청 카드와 높이를 맞추려고 칸 높이를 꽉 채운다.
import { Badge, Button, Card, Group, Progress, Skeleton, Stack, Text } from '@mantine/core'
import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router'
import { fetchMyProfile } from '../../api/profile'
import { fetchTemperature } from '../../api/reviews'
import { ROLE_LABELS } from '../../constants/labels'
import { MAX_TEMPERATURE, formatTemperature, temperatureColor } from '../../lib/temperature'

/** 요약·평가 요청 카드가 같이 쓰는 최소 높이 */
export const SUMMARY_CARD_MIN_HEIGHT = 190

/** 협업 온도 한 줄(라벨·숫자·막대) + 받은 칭찬 배지 */
function TemperatureSummary({ userId }: { userId: number }) {
  // 프로필 상세(CollabTemperatureSection)와 같은 키라서 서로 캐시를 나눠 쓴다
  const { data, isPending, isError } = useQuery({
    queryKey: ['users', userId, 'temperature'],
    queryFn: ({ signal }) => fetchTemperature(userId, signal),
    // 온도를 못 불러와도 카드의 나머지와 아래 탭은 보여야 해서 토스트 대신 이 칸에서만 안내한다
    meta: { handlesError: true },
  })

  if (isPending) return <Skeleton h={44} />
  if (isError) {
    return (
      <Text c="dimmed" size="sm">
        협업 온도를 불러오지 못했어요
      </Text>
    )
  }

  const color = temperatureColor(data.temperature)

  return (
    <Stack gap={8}>
      <Group gap="xs" wrap="nowrap">
        <Text size="sm" c="dimmed" style={{ flexShrink: 0 }}>
          협업 온도
        </Text>
        <Text fw={700} size="lg" c={color} lh={1} style={{ flexShrink: 0 }}>
          {formatTemperature(data.temperature)}
        </Text>
        <Progress
          value={(data.temperature / MAX_TEMPERATURE) * 100}
          color={color}
          size="sm"
          radius="xl"
          style={{ flex: 1 }}
          aria-label="협업 온도"
        />
      </Group>
      {data.fewReviews ? (
        <Text size="xs" c="dimmed">
          아직 협업 기록이 적어요
        </Text>
      ) : (
        data.topPraises.length > 0 && (
          <Group gap={6}>
            {data.topPraises.map((praise) => (
              <Badge key={praise.code} variant="light" color="teal" tt="none">
                {praise.label} · {praise.count}
              </Badge>
            ))}
          </Group>
        )
      )}
    </Stack>
  )
}

export function MyProfileCard() {
  // 로그인·프로필 편집 화면이 채워 두는 키와 같아서, 편집 후 돌아오면 바뀐 값이 바로 보인다
  const { data: profile, isPending, isError, error, refetch, isFetching } = useQuery({
    queryKey: ['users', 'me'],
    queryFn: ({ signal }) => fetchMyProfile(signal),
    meta: { handlesError: true },
  })

  if (isPending) return <Skeleton h={SUMMARY_CARD_MIN_HEIGHT} radius="md" />

  if (isError) {
    return (
      <Card withBorder radius="md" padding="lg" mih={SUMMARY_CARD_MIN_HEIGHT}>
        <Group justify="space-between">
          <Stack gap={2}>
            <Text fw={600}>내 프로필을 불러오지 못했어요</Text>
            <Text c="dimmed" size="sm">
              {error.message}
            </Text>
          </Stack>
          <Button variant="light" loading={isFetching} onClick={() => void refetch()}>
            다시 시도
          </Button>
        </Group>
      </Card>
    )
  }

  const subtitle = [profile.major, profile.grade ? `${profile.grade}학년` : null].filter(Boolean).join(' · ')

  return (
    <Card withBorder radius="md" padding="lg" mih={SUMMARY_CARD_MIN_HEIGHT} h="100%">
      {/* 이름 줄은 위, 협업 온도는 아래에 붙여서 카드가 길어져도 가운데가 고르게 빈다 */}
      <Stack gap="md" justify="space-between" h="100%">
        <Group justify="space-between" align="flex-start" wrap="nowrap">
          <Stack gap={4} style={{ minWidth: 0 }}>
            <Group gap="xs" wrap="nowrap">
              <Text fw={700} fz="xl" truncate>
                {profile.name}
              </Text>
              {profile.preferredRole && <Badge variant="light">{ROLE_LABELS[profile.preferredRole]}</Badge>}
            </Group>
            {subtitle && (
              <Text c="dimmed" size="sm">
                {subtitle}
              </Text>
            )}
          </Stack>
          <Button component={Link} to={`/users/${profile.userId}`} variant="subtle" size="xs" style={{ flexShrink: 0 }}>
            내 프로필 보기 →
          </Button>
        </Group>
        <TemperatureSummary userId={profile.userId} />
      </Stack>
    </Card>
  )
}
