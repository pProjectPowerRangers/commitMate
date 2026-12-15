import { Alert, Anchor, Badge, Button, Card, Center, Chip, Group, Stack, Text, Title } from '@mantine/core'
import { notifications } from '@mantine/notifications'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link, useParams } from 'react-router'
import {
  fetchKeywordOptions,
  fetchReviewTargets,
  submitReview,
  type KeywordOptions,
  type ReviewTargets,
  type ReviewTargetStatus,
} from '../api/reviews'
import { PageLoader } from '../components/PageLoader'
import { ROLE_LABELS } from '../constants/labels'
import { dDayLabel, shortDate } from '../lib/date'
import NotFoundPage from './NotFoundPage'

type Target = ReviewTargets['targets'][number]

const STATUS_TEXT: Record<Exclude<ReviewTargetStatus, 'REVIEWABLE'>, { label: string; color: string; hint: string }> = {
  REVIEWED: { label: '평가 완료', color: 'teal', hint: '평가는 제출 후 고칠 수 없어요.' },
  TOO_SHORT: { label: '평가 불가', color: 'gray', hint: '팀에서 7일 이상 함께한 팀원만 평가할 수 있어요.' },
  CLOSED: { label: '기간 아님', color: 'gray', hint: '프로젝트 완료 후 14일 안에만 평가할 수 있어요.' },
}

/** "2026-12-26T18:00:00+09:00" → "2026-12-26" (서버 시각은 서울 기준이라 앞의 날짜를 그대로 쓴다) */
function dateOf(isoDateTime: string) {
  return isoDateTime.slice(0, 10)
}

/** 키워드 칩 묶음. max개를 고르면 나머지는 못 누른다 */
function KeywordChips({
  options,
  value,
  onChange,
  max,
  color,
}: {
  options: { code: string; label: string }[]
  value: string[]
  onChange: (value: string[]) => void
  max: number
  color: string
}) {
  return (
    <Chip.Group multiple value={value} onChange={onChange}>
      <Group gap={6}>
        {options.map((option) => (
          <Chip
            key={option.code}
            value={option.code}
            size="sm"
            color={color}
            disabled={!value.includes(option.code) && value.length >= max}
          >
            {option.label}
          </Chip>
        ))}
      </Group>
    </Chip.Group>
  )
}

/** 팀원 한 명을 평가하는 칸: 칭찬(협업 태도·기술 역량) + 아쉬움, 각각 최대 3개 */
function ReviewForm({ projectId, target, keywords }: { projectId: number; target: Target; keywords: KeywordOptions }) {
  const [praises, setPraises] = useState<string[]>([])
  const [regrets, setRegrets] = useState<string[]>([])
  const queryClient = useQueryClient()
  const max = keywords.maxPerKind

  const submit = useMutation({
    mutationFn: () => submitReview(projectId, { revieweeId: target.userId, praises, regrets }),
    onSuccess: () => {
      notifications.show({ color: 'teal', title: '평가를 남겼어요', message: `${target.name ?? '팀원'}님 평가 완료` })
    },
    // 성공이든 "이미 평가함(409)"이든 화면을 서버 상태로 다시 맞춘다
    onSettled: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: ['projects', projectId, 'reviews'] }),
        queryClient.invalidateQueries({ queryKey: ['users', target.userId, 'temperature'] }),
        queryClient.invalidateQueries({ queryKey: ['me', 'review-requests'] }),
      ]),
  })

  const praiseGroup = (group: 'ATTITUDE' | 'SKILL') => keywords.praises.filter((p) => p.group === group)
  // 칭찬은 두 묶음으로 나눠 보여 주지만 개수 제한(3개)은 합쳐서 센다
  const setGroup = (group: 'ATTITUDE' | 'SKILL') => (value: string[]) => {
    const others = praises.filter((code) => !praiseGroup(group).some((p) => p.code === code))
    setPraises([...others, ...value])
  }
  const groupValue = (group: 'ATTITUDE' | 'SKILL') =>
    praises.filter((code) => praiseGroup(group).some((p) => p.code === code))
  const praiseOptions = (group: 'ATTITUDE' | 'SKILL') => ({
    options: praiseGroup(group),
    value: groupValue(group),
    onChange: setGroup(group),
    // 다른 묶음에서 고른 것까지 합쳐 3개면 더 못 고르게
    max: max - (praises.length - groupValue(group).length),
  })

  return (
    <Stack gap="sm">
      <Stack gap={6}>
        <Text size="sm" fw={600}>
          칭찬 <Text span c="dimmed" size="xs">({praises.length}/{max}, 프로필에 횟수가 공개돼요)</Text>
        </Text>
        <Text size="xs" c="dimmed">협업 태도</Text>
        <KeywordChips {...praiseOptions('ATTITUDE')} color="teal" />
        <Text size="xs" c="dimmed">기술 역량</Text>
        <KeywordChips {...praiseOptions('SKILL')} color="teal" />
      </Stack>
      <Stack gap={6}>
        <Text size="sm" fw={600}>
          아쉬움{' '}
          <Text span c="dimmed" size="xs">
            ({regrets.length}/{max}, 공개되지 않고 온도에만 반영돼요. 본인만 횟수를 볼 수 있어요)
          </Text>
        </Text>
        <KeywordChips options={keywords.regrets} value={regrets} onChange={setRegrets} max={max} color="orange" />
      </Stack>
      <Group justify="space-between">
        <Text size="xs" c="dimmed">
          제출한 평가는 고치거나 지울 수 없어요.
        </Text>
        <Button
          loading={submit.isPending}
          disabled={praises.length + regrets.length === 0}
          onClick={() => submit.mutate()}
        >
          평가 남기기
        </Button>
      </Group>
    </Stack>
  )
}

function TargetCard({ projectId, target, keywords }: { projectId: number; target: Target; keywords: KeywordOptions }) {
  const done = target.status !== 'REVIEWABLE' ? STATUS_TEXT[target.status] : null
  return (
    <Card withBorder radius="md" padding="md">
      <Stack gap="sm">
        <Group justify="space-between">
          <Group gap="xs">
            <Anchor component={Link} to={`/users/${target.userId}`} fw={600} c="inherit">
              {target.name ?? `사용자 #${target.userId}`}
            </Anchor>
            <Badge variant="light" color="gray" tt="none">
              {ROLE_LABELS[target.role]}
            </Badge>
            {target.leader && (
              <Badge size="sm" variant="light">
                팀장
              </Badge>
            )}
          </Group>
          {done && (
            <Badge color={done.color} variant="light">
              {done.label}
            </Badge>
          )}
        </Group>
        {done ? (
          <Text size="sm" c="dimmed">
            {done.hint}
          </Text>
        ) : (
          <ReviewForm projectId={projectId} target={target} keywords={keywords} />
        )}
      </Stack>
    </Card>
  )
}

/** 팀원 평가 (/projects/:projectId/reviews, 로그인 필요, 팀원만). 완료 후 14일 안에 키워드로 평가한다 (B-8) */
export default function ProjectReviewPage() {
  const params = useParams()
  const projectId = Number(params.projectId)
  const validId = Number.isInteger(projectId) && projectId > 0

  const targets = useQuery({
    queryKey: ['projects', projectId, 'reviews'],
    queryFn: ({ signal }) => fetchReviewTargets(projectId, signal),
    enabled: validId,
    meta: { handlesError: true },
  })
  const keywords = useQuery({
    queryKey: ['reviews', 'keywords'],
    queryFn: ({ signal }) => fetchKeywordOptions(signal),
    staleTime: Infinity, // 키워드 목록은 배포 전까지 안 바뀐다
  })

  if (!validId || targets.error?.status === 404) return <NotFoundPage />
  if (targets.isError) {
    return (
      <Center h={240}>
        <Stack align="center" gap="xs">
          <Text fw={600}>
            {targets.error.status === 403 ? '이 프로젝트 팀원만 평가할 수 있어요' : '평가 화면을 불러오지 못했어요'}
          </Text>
          <Button component={Link} to="/mypage" variant="light">
            마이페이지로
          </Button>
        </Stack>
      </Center>
    )
  }
  if (targets.isPending || keywords.isPending) return <PageLoader />
  if (keywords.isError) return <Text c="dimmed">평가 키워드를 불러오지 못했어요</Text>

  const data = targets.data
  return (
    <Stack gap="lg">
      <Anchor component={Link} to={`/projects/${projectId}`} size="sm" c="dimmed">
        ← {data.projectTitle}
      </Anchor>
      <Stack gap={4}>
        <Title order={2}>팀원 평가</Title>
        <Text c="dimmed" size="sm">
          함께한 팀원을 키워드로 평가해 주세요. 칭찬 1개마다 +0.1℃, 아쉬움 1개마다 −0.2℃ 상대의 협업 온도에 반영돼요.
        </Text>
      </Stack>

      {data.open && data.reviewDeadline ? (
        <Alert color="blue" variant="light">
          {shortDate(dateOf(data.reviewDeadline))}까지 평가할 수 있어요 ({dDayLabel(dateOf(data.reviewDeadline))})
        </Alert>
      ) : (
        <Alert color="gray" variant="light">
          {data.completedAt ? '평가 기간(완료 후 14일)이 지났어요.' : '프로젝트가 완료되면 평가할 수 있어요.'}
        </Alert>
      )}

      {data.targets.length === 0 ? (
        <Text c="dimmed">평가할 팀원이 없어요.</Text>
      ) : (
        <Stack gap="sm">
          {data.targets.map((target) => (
            <TargetCard key={target.userId} projectId={projectId} target={target} keywords={keywords.data} />
          ))}
        </Stack>
      )}
    </Stack>
  )
}
