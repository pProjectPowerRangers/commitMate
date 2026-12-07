import { Alert, Badge, Button, Center, Grid, Group, Paper, Progress, RingProgress, Stack, Text, Title } from '@mantine/core'
import type { ReactNode } from 'react'
import { useQuery } from '@tanstack/react-query'
import { IS_BALANCE_MOCK, fetchTeamBalance, teamBalanceQueryKey, type BalanceRole, type SuggestionType, type TeamBalance } from '../../api/balance'
import type { ApiError } from '../../api/errors'
import { PageLoader } from '../../components/PageLoader'
import { SkillLevelChart } from './SkillLevelChart'

const SUGGESTION_STYLE: Record<SuggestionType, { color: string; label: string }> = {
  SKILL_MISSING: { color: 'red', label: '비어 있는 기술' },
  SKILL_PARTIAL: { color: 'orange', label: '레벨이 부족한 기술' },
  ROLE_OPEN: { color: 'blue', label: '남은 자리' },
  ALL_COVERED: { color: 'teal', label: '모두 채워졌어요' },
}

const calculatedAtFormat = new Intl.DateTimeFormat('ko-KR', {
  month: 'long',
  day: 'numeric',
  hour: '2-digit',
  minute: '2-digit',
  hour12: false,
  timeZone: 'Asia/Seoul',
})

function SectionCard({ title, children }: { title: string; children: ReactNode }) {
  return (
    <Paper withBorder radius="md" p="md" h="100%">
      <Stack gap="sm">
        <Title order={4}>{title}</Title>
        {children}
      </Stack>
    </Paper>
  )
}

function CoverageCard({ coverage }: { coverage: NonNullable<TeamBalance['coverage']> }) {
  return (
    <SectionCard title="팀 커버리지">
      <Group wrap="nowrap">
        <RingProgress
          size={120}
          thickness={12}
          roundCaps
          sections={[{ value: coverage.score, color: coverage.fullyCovered ? 'teal' : 'blue' }]}
          label={
            <Text ta="center" fw={700} fz={26} aria-label={`커버리지 ${coverage.score}점`}>
              {coverage.score}
            </Text>
          }
        />
        <Stack gap={6}>
          {coverage.fullyCovered ? (
            <Badge color="teal" variant="light">
              요구 기술 모두 충족
            </Badge>
          ) : (
            <Badge color="blue" variant="light">
              100점 중 {coverage.score}점
            </Badge>
          )}
          <Text size="xs" c="dimmed">
            요구 기술을 지금 팀이 얼마나 채웠는지 보여 주는 판단 보조 지표예요. 필수 기술을 우대 기술보다 무겁게 계산해요.
          </Text>
        </Stack>
      </Group>
    </SectionCard>
  )
}

function Suggestions({ suggestions }: { suggestions: TeamBalance['suggestions'] }) {
  return (
    <SectionCard title="제안">
      <Stack gap="xs">
        {suggestions.map((suggestion, index) => {
          const style = SUGGESTION_STYLE[suggestion.type]
          return (
            <Alert key={`${suggestion.type}-${suggestion.targetId ?? index}`} color={style.color} variant="light" title={style.label} p="sm">
              {suggestion.message}
            </Alert>
          )
        })}
      </Stack>
    </SectionCard>
  )
}

function RoleRow({ role }: { role: BalanceRole }) {
  const full = role.status === 'FULL'
  const percent = role.capacity > 0 ? (role.filled / role.capacity) * 100 : 0
  return (
    <Stack gap={4}>
      <Group justify="space-between" wrap="nowrap">
        <Text size="sm" fw={500}>
          {role.name}
        </Text>
        <Group gap={6} wrap="nowrap">
          <Text size="sm">
            {role.filled}/{role.capacity}명
          </Text>
          <Badge size="sm" variant="light" color={full ? 'teal' : 'blue'}>
            {full ? '충원 완료' : `${role.remaining}자리 남음`}
          </Badge>
        </Group>
      </Group>
      <Progress value={percent} color={full ? 'teal' : 'blue'} size="sm" aria-label={`${role.name} 충원 ${role.filled}/${role.capacity}`} />
    </Stack>
  )
}

function errorMessage(error: ApiError): string {
  if (error.status === 403) return '팀장만 팀 밸런스를 볼 수 있어요.'
  if (error.status === 404) return '프로젝트를 찾을 수 없어요.'
  return error.message
}

type Props = {
  projectId: number
  /** "지원자 검토하기" → 지원자 탭으로 이동 */
  onReviewApplicants: () => void
}

/** 프로젝트 관리 > 팀 밸런스 탭 (D-4, API는 C-4 GET /api/projects/{id}/balance) */
export function TeamBalanceTab({ projectId, onReviewApplicants }: Props) {
  const { data, isPending, isError, error, refetch, isRefetching } = useQuery({
    queryKey: teamBalanceQueryKey(projectId),
    queryFn: ({ signal }) => fetchTeamBalance(projectId, signal),
    meta: { handlesError: true }, // 403·404 등은 탭 안에서 직접 보여준다
  })

  if (isPending) return <PageLoader />

  if (isError) {
    const retryable = error.status !== 403 && error.status !== 404
    return (
      <Alert color="red" variant="light" title="팀 밸런스를 불러오지 못했어요">
        <Stack gap="xs" align="flex-start">
          <Text size="sm">{errorMessage(error)}</Text>
          {retryable && (
            <Button size="xs" variant="light" color="red" loading={isRefetching} onClick={() => void refetch()}>
              다시 시도
            </Button>
          )}
        </Stack>
      </Alert>
    )
  }

  const { coverage, skills, roles, suggestions, pendingApplicantCount, calculatedAt } = data

  return (
    <Stack gap="md">
      {IS_BALANCE_MOCK && (
        <Alert color="yellow" variant="light" title="예시 데이터예요">
          팀 밸런스 API 연결 전이라 모든 프로젝트에 같은 예시가 보여요. 실제 팀원·지원자 정보가 아니에요.
        </Alert>
      )}
      <Group justify="space-between">
        <Text size="xs" c="dimmed">
          승인된 팀원(팀장 포함) 기준 · {calculatedAtFormat.format(new Date(calculatedAt))} 계산
        </Text>
        <Button size="xs" variant="subtle" loading={isRefetching} onClick={() => void refetch()}>
          새로고침
        </Button>
      </Group>

      {(coverage || suggestions.length > 0) && (
        <Grid align="stretch">
          {coverage && (
            <Grid.Col span={suggestions.length > 0 ? 5 : 12}>
              <CoverageCard coverage={coverage} />
            </Grid.Col>
          )}
          {suggestions.length > 0 && (
            <Grid.Col span={coverage ? 7 : 12}>
              <Suggestions suggestions={suggestions} />
            </Grid.Col>
          )}
        </Grid>
      )}

      <Grid align="stretch">
        {coverage && skills.length > 0 && (
          <Grid.Col span={8}>
            <SectionCard title="기술별 역량">
              <SkillLevelChart skills={skills} />
            </SectionCard>
          </Grid.Col>
        )}
        <Grid.Col span={coverage && skills.length > 0 ? 4 : 12}>
          <Stack gap="md" h="100%">
            <SectionCard title="역할별 충원">
              {roles.length > 0 ? (
                <Stack gap="md">
                  {roles.map((role) => (
                    <RoleRow key={role.roleId} role={role} />
                  ))}
                </Stack>
              ) : (
                <Text size="sm" c="dimmed">
                  모집 역할이 없어요.
                </Text>
              )}
            </SectionCard>
            <Paper withBorder radius="md" p="md">
              {pendingApplicantCount > 0 ? (
                <Center>
                  <Button onClick={onReviewApplicants}>지원자 {pendingApplicantCount}명 검토하기</Button>
                </Center>
              ) : (
                <Text size="sm" c="dimmed" ta="center">
                  검토할 지원자가 없어요.
                </Text>
              )}
            </Paper>
          </Stack>
        </Grid.Col>
      </Grid>
    </Stack>
  )
}
