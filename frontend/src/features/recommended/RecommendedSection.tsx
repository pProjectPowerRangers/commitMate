// 홈(프로젝트 목록) 위쪽 "나에게 맞는 프로젝트" (C-11 최소안).
// 로그인했을 때만 보이고, 추천이 0개거나 불러오기에 실패하면 섹션을 통째로 숨긴다 (아래 목록은 그대로 쓸 수 있게).
import { Anchor, Badge, Card, Group, ScrollArea, Stack, Text, Title } from '@mantine/core'
import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router'
import { useSession } from '../../auth/useSession'
import { dDayLabel } from '../../lib/date'
import { fetchRecommended, type RecommendedItem } from './api'

/** 추천 카드 한 장: 제목, 기여도·매칭 점수, 추천 이유 한 줄. 카드 전체가 상세 링크 */
function RecommendedCard({ item }: { item: RecommendedItem }) {
  return (
    <Card component={Link} to={`/projects/${item.project.id}`} withBorder radius="md" padding="md" w={240}>
      <Stack gap={6}>
        <Group justify="space-between" wrap="nowrap">
          <Badge variant="light">{item.contribution !== null ? `기여도 ${item.contribution}` : '팀 충족'}</Badge>
          <Text size="xs" c="dimmed">
            {dDayLabel(item.project.deadline)}
          </Text>
        </Group>
        <Text fw={700} lineClamp={1}>
          {item.project.title}
        </Text>
        <Text size="xs" c="dimmed">
          매칭 {item.matchScore}점 · {item.project.totalRemaining}자리 남음
        </Text>
        {item.reason && (
          <Text size="xs" lineClamp={2}>
            {item.reason}
          </Text>
        )}
      </Stack>
    </Card>
  )
}

export function RecommendedSection() {
  const { status } = useSession()
  const loggedIn = status === 'authenticated'

  const { data } = useQuery({
    queryKey: ['projects', 'recommended'],
    queryFn: ({ signal }) => fetchRecommended(signal),
    enabled: loggedIn,
    meta: { handlesError: true }, // 실패하면 섹션만 숨김 (전역 에러 토스트 없음)
  })

  if (!loggedIn || !data || data.projects.length === 0) return null

  return (
    <Stack gap="xs">
      <Group justify="space-between" align="baseline">
        <Title order={4}>나에게 맞는 프로젝트</Title>
        <Text size="xs" c="dimmed">
          내가 합류하면 팀의 빈 기술을 많이 채우는 순서예요
        </Text>
      </Group>
      {!data.hasSkills && (
        <Text size="xs" c="orange">
          보유 기술을 등록하면 더 잘 맞는 프로젝트를 찾아 드려요.{' '}
          <Anchor component={Link} to="/profile/edit" size="xs">
            프로필 수정
          </Anchor>
        </Text>
      )}
      <ScrollArea type="auto" offsetScrollbars>
        <Group gap="sm" wrap="nowrap" align="stretch" pb={4}>
          {data.projects.map((item) => (
            <RecommendedCard key={item.project.id} item={item} />
          ))}
        </Group>
      </ScrollArea>
    </Stack>
  )
}
