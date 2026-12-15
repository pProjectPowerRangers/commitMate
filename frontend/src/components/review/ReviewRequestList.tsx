// 마이페이지 "평가할 팀원" (B-8, 상세 설계 7장 마이페이지 "평가할 팀원 목록").
// 평가 기간(완료 후 14일) 안이고 아직 평가하지 않은 팀원이 남은 프로젝트만 보인다. 없으면 아무것도 안 그린다.
import { Alert, Button, Group, Stack, Text } from '@mantine/core'
import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router'
import { fetchReviewRequests } from '../../api/reviews'
import { dDayLabel, shortDate } from '../../lib/date'

export function ReviewRequestList() {
  const { data } = useQuery({
    queryKey: ['me', 'review-requests'],
    queryFn: ({ signal }) => fetchReviewRequests(signal),
    // 이 칸이 안 떠도 마이페이지의 나머지는 써야 해서 에러 토스트는 띄우지 않는다
    meta: { handlesError: true },
  })

  if (!data || data.length === 0) return null

  return (
    <Alert color="teal" variant="light" title="함께한 팀원을 평가해 주세요">
      <Stack gap="xs">
        {data.map((request) => {
          const deadline = request.reviewDeadline.slice(0, 10)
          return (
            <Group key={request.projectId} justify="space-between" wrap="nowrap">
              <Text size="sm" truncate>
                <b>{request.projectTitle}</b> · 남은 팀원 {request.remaining}명 · {shortDate(deadline)}까지 ({dDayLabel(deadline)})
              </Text>
              <Button size="xs" component={Link} to={`/projects/${request.projectId}/reviews`}>
                평가하기
              </Button>
            </Group>
          )
        })}
      </Stack>
    </Alert>
  )
}
