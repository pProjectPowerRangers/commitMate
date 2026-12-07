// 프로젝트 관리 > 지원자 탭 (팀장 전용). 정렬 3종 + 상태 필터 + 카드 목록 + 상세 서랍.
import { Alert, Group, SegmentedControl, Skeleton, Stack, Text } from '@mantine/core'
import { useState } from 'react'
import { USE_MOCK } from '../api'
import { SORT_OPTIONS, STATUS_FILTER_OPTIONS } from '../labels'
import { useApplicants } from '../queries'
import type { ApplicantSort, ApplicantStatusFilter } from '../types'
import { ApplicantCard } from './ApplicantCard'
import { ApplicantDetailDrawer } from './ApplicantDetailDrawer'

export function ApplicantsTab({ projectId }: { projectId: number }) {
  const [sort, setSort] = useState<ApplicantSort>('contribution')
  const [status, setStatus] = useState<ApplicantStatusFilter>('PENDING')
  // 상세 서랍에 띄울 지원서 번호. null이면 닫힘
  const [openId, setOpenId] = useState<number | null>(null)

  const { data, isPending, isError, error } = useApplicants(projectId, sort, status)

  return (
    <Stack gap="md">
      {USE_MOCK && (
        <Alert color="yellow" variant="light" py={6}>
          <Text size="xs">지금은 예시 데이터예요. 지원자 조회 API(C-4)가 연결되면 실제 지원자가 보여요.</Text>
        </Alert>
      )}

      <Group justify="space-between">
        <SegmentedControl
          size="xs"
          value={status}
          onChange={(value) => setStatus(value as ApplicantStatusFilter)}
          data={STATUS_FILTER_OPTIONS}
        />
        <SegmentedControl
          size="xs"
          value={sort}
          onChange={(value) => setSort(value as ApplicantSort)}
          data={SORT_OPTIONS}
        />
      </Group>

      {data && (
        <Text size="sm" c="dimmed">
          지금 팀 커버리지 <b>{data.teamCoverage.score}</b>
          {data.teamCoverage.fullyCovered && ' · 요구 기술을 모두 충족한 팀이에요. 기여도 대신 매칭 점수로 비교해 주세요.'}
        </Text>
      )}

      {isPending && (
        <Stack gap="sm">
          <Skeleton h={96} radius="md" />
          <Skeleton h={96} radius="md" />
        </Stack>
      )}

      {isError && (
        <Alert color="red" title={error.status === 403 ? '팀장만 볼 수 있어요' : '지원자를 불러오지 못했어요'}>
          {error.message}
        </Alert>
      )}

      {data && data.applicants.length === 0 && (
        <Text c="dimmed" ta="center" py="xl">
          {status === 'PENDING' ? '검토할 지원자가 아직 없어요.' : '해당하는 지원자가 없어요.'}
        </Text>
      )}

      {data?.applicants.map((item) => (
        <ApplicantCard key={item.applicationId} projectId={projectId} item={item} onOpen={setOpenId} />
      ))}

      <Text size="xs" c="dimmed" ta="center">
        점수는 참고용이며 실력 평가가 아닙니다.
      </Text>

      <ApplicantDetailDrawer projectId={projectId} applicationId={openId} onClose={() => setOpenId(null)} />
    </Stack>
  )
}
