// 마이페이지 "평가할 팀원" (B-8, 상세 설계 7장 마이페이지 "평가할 팀원 목록").
// 평가 기간(완료 후 14일) 안이고 아직 평가하지 않은 팀원이 남은 프로젝트만 보인다.
// D-15: 내 프로필 요약 카드 옆에 같은 높이로 놓인다. 프로젝트가 많아져도 카드가 길어지지 않게,
// 3줄 높이를 넘으면 카드 안에서 스크롤한다. 평가할 팀원이 없으면 같은 자리에 빈 상태 카드를 둬서 두 칸 모양을 유지한다.
// 불러오는 중엔 같은 높이의 자리 표시를 둬서 나중에 카드가 갑자기 나타나지 않게 하고,
// 실패하면 이 칸만 비운다 (마이페이지의 나머지는 써야 하니 토스트도 띄우지 않는다).
import { Badge, Box, Button, Card, Group, Skeleton, Stack, Text } from '@mantine/core'
import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router'
import { fetchReviewRequests } from '../../api/reviews'
import { dDayLabel, shortDate } from '../../lib/date'
import { SUMMARY_CARD_MIN_HEIGHT } from '../profile/MyProfileCard'

/** 목록이 이 높이(약 3줄)를 넘으면 스크롤. 요약 카드 최소 높이에서 여백·제목 줄을 뺀 값 */
const LIST_MAX_HEIGHT = 112

export function ReviewRequestList() {
  const { data, isPending, isError } = useQuery({
    queryKey: ['me', 'review-requests'],
    queryFn: ({ signal }) => fetchReviewRequests(signal),
    // 이 칸이 안 떠도 마이페이지의 나머지는 써야 해서 에러 토스트는 띄우지 않는다
    meta: { handlesError: true },
  })

  if (isPending) return <Skeleton h={SUMMARY_CARD_MIN_HEIGHT} radius="md" />
  if (isError) return null

  if (data.length === 0) {
    return (
      <Card withBorder radius="md" padding="lg" mih={SUMMARY_CARD_MIN_HEIGHT} h="100%" bg="teal.0" style={{ borderColor: 'var(--mantine-color-teal-2)' }}>
        <Stack gap={4} justify="center" align="center" h="100%" ta="center">
          <Text fw={600} c="teal.8">
            지금 평가할 팀원이 없어요
          </Text>
          <Text size="sm" c="teal.7">
            프로젝트가 끝나면 14일 동안 함께한 팀원을 평가할 수 있어요.
          </Text>
        </Stack>
      </Card>
    )
  }

  return (
    <Card radius="md" padding="lg" mih={SUMMARY_CARD_MIN_HEIGHT} h="100%" bg="teal.0" withBorder style={{ borderColor: 'var(--mantine-color-teal-2)' }}>
      <Stack gap="sm">
        <Group gap="xs">
          <Text fw={700} c="teal.8">
            함께한 팀원을 평가해 주세요
          </Text>
          <Badge color="teal" variant="filled" size="sm" circle={data.length < 10}>
            {data.length}
          </Badge>
        </Group>
        {/*
          세로로만 스크롤한다. Mantine ScrollArea는 안쪽 상자가 긴 제목만큼 넓어져서 말줄임이 안 되고
          평가하기 버튼이 스크롤 막대 밑으로 밀려 들어가, 자기 폭만큼 자리를 차지하는 브라우저 기본 스크롤을 쓴다
        */}
        <Box mah={LIST_MAX_HEIGHT} style={{ overflowY: 'auto', overflowX: 'hidden' }}>
          <Stack gap="xs" pr={4}>
            {data.map((request) => {
              const deadline = request.reviewDeadline.slice(0, 10)
              return (
                <Group key={request.projectId} justify="space-between" wrap="nowrap" gap="sm">
                  <Text size="sm" truncate>
                    <b>{request.projectTitle}</b> · 남은 팀원 {request.remaining}명 · {shortDate(deadline)}까지 ({dDayLabel(deadline)})
                  </Text>
                  <Button size="xs" color="teal" component={Link} to={`/projects/${request.projectId}/reviews`} style={{ flexShrink: 0 }}>
                    평가하기
                  </Button>
                </Group>
              )
            })}
          </Stack>
        </Box>
      </Stack>
    </Card>
  )
}
