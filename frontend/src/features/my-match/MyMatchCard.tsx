// 프로젝트 상세 오른쪽의 "내 매칭 미리보기" 카드 (C-9).
// 점수·기여도·이유는 서버가 계산한 값을 그대로 보여 준다 (지원 뒤 팀장이 보는 숫자와 같음).
import { Anchor, Badge, Divider, Group, Paper, Progress, Stack, Text } from '@mantine/core'
import { useQuery } from '@tanstack/react-query'
import { Link, useLocation } from 'react-router'
import { useSession } from '../../auth/useSession'
import { SkillCompareRow } from '../applicants/components/SkillCompareRow'
import { fetchMyMatch, type MyMatch } from './api'

/** 매칭 점수 부분 하나 (기술 60% · 관심 분야 20% · 가능 시간 20%) */
function ScoreLine({ label, value }: { label: string; value: number }) {
  return (
    <div>
      <Group justify="space-between" mb={2}>
        <Text size="xs" c="dimmed">
          {label}
        </Text>
        <Text size="xs" fw={600}>
          {value}
        </Text>
      </Group>
      <Progress value={value} size="xs" />
    </div>
  )
}

/** 기여도 칸: 팀원·팀장·팀 100%일 때는 숫자 대신 이유 문구 */
function ContributionText({ match }: { match: MyMatch }) {
  if (match.viewer === 'LEADER') return <Text size="sm">내가 만든 프로젝트예요</Text>
  if (match.viewer === 'MEMBER') return <Text size="sm">이미 이 팀의 팀원이에요</Text>
  if (match.contribution === null) return <Text size="sm">요구 기술을 모두 충족한 팀이에요</Text>
  return (
    <Text size="sm">
      기여도 <b>{match.contribution}</b>
      {match.coverage && (
        <Text span size="xs" c="dimmed" ml={6}>
          팀 커버리지 {match.coverage.before} → {match.coverage.after}
        </Text>
      )}
    </Text>
  )
}

function MyMatchBody({ match }: { match: MyMatch }) {
  return (
    <Stack gap="sm">
      <Group justify="space-between" align="baseline">
        <Text fw={700} size="sm">
          내 매칭 미리보기
        </Text>
        <Badge size="lg" variant="light">
          {match.matchScore}점
        </Badge>
      </Group>
      <ContributionText match={match} />
      {!match.hasSkills && (
        <Text size="xs" c="orange">
          프로필에 보유 기술을 등록하면 점수가 정확해져요.{' '}
          <Anchor component={Link} to="/profile/edit" size="xs">
            프로필 수정
          </Anchor>
        </Text>
      )}
      <Stack gap={6}>
        <ScoreLine label="기술 (60%)" value={match.scores.skill} />
        <ScoreLine label="관심 분야 (20%)" value={match.scores.interest} />
        <ScoreLine label="가능 시간 (20%)" value={match.scores.availability} />
      </Stack>
      {match.reasons.length > 0 && (
        <Stack gap={2}>
          {match.reasons.map((reason) => (
            <Text key={reason} size="xs">
              · {reason}
            </Text>
          ))}
        </Stack>
      )}
      {match.skills.length > 0 && (
        <>
          <Divider />
          <Stack gap="xs">
            {match.skills.map((skill) => (
              <SkillCompareRow key={skill.skillId} skill={skill} />
            ))}
          </Stack>
        </>
      )}
    </Stack>
  )
}

/**
 * 로그인 상태면 서버에서 미리보기를 받아 보여 주고, 비로그인이면 로그인 안내만 보여 준다.
 * 로그인·로그아웃이 바뀌면 queryClient의 onSessionConfirmed가 다시 불러온다.
 */
export function MyMatchCard({ projectId }: { projectId: number }) {
  const { status } = useSession()
  const location = useLocation()
  const loggedIn = status === 'authenticated'

  const { data, isPending, isError } = useQuery({
    queryKey: ['projects', projectId, 'my-match'],
    queryFn: ({ signal }) => fetchMyMatch(projectId, signal),
    enabled: loggedIn,
    meta: { handlesError: true }, // 실패해도 상세 화면은 그대로 두고 이 카드만 안내 문구
  })

  if (status === 'checking' || status === 'unavailable') {
    // 로그인 확인 중이거나 서버에 못 닿음 → 안내 문구만 (확정되면 다시 그려짐)
    return (
      <Paper withBorder radius="md" p="lg" bg="gray.0">
        <Text fw={700} size="sm">
          내 매칭 미리보기
        </Text>
        <Text c="dimmed" size="xs">
          로그인 상태를 확인하고 있어요.
        </Text>
      </Paper>
    )
  }
  if (!loggedIn) {
    return (
      <Paper withBorder radius="md" p="lg" bg="gray.0">
        <Text fw={700} size="sm">
          내 매칭 미리보기
        </Text>
        <Text c="dimmed" size="xs">
          <Anchor component={Link} to="/login" state={{ from: location }} size="xs">
            로그인
          </Anchor>
          하면 이 프로젝트와 내 매칭 점수·기여도를 미리 볼 수 있어요.
        </Text>
      </Paper>
    )
  }
  return (
    <Paper withBorder radius="md" p="lg">
      {isPending && (
        <Text c="dimmed" size="xs">
          매칭 점수를 계산하고 있어요…
        </Text>
      )}
      {isError && (
        <Text c="dimmed" size="xs">
          매칭 점수를 불러오지 못했어요.
        </Text>
      )}
      {data && <MyMatchBody match={data} />}
    </Paper>
  )
}
