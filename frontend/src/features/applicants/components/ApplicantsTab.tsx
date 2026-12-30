// 프로젝트 관리 > 지원자 탭 (팀장 전용). 정렬 3종 + 상태 필터 + 카드 목록 + 상세 서랍.
// 지원자 탭 화면 전체를 그림.
// 필터·정렬 버튼, 커버리지 한 줄, 카드 목록, 상세 서랍을 배치하고, 어떤 정렬/필터/카드가 선택됐는지 기억하는 곳.
// 백엔드로 치면 컨트롤러. 직접 계산하지 않고 받은 걸 나눠줌.
import { Alert, Group, SegmentedControl, Skeleton, Stack, Text } from '@mantine/core'
import { useState } from 'react'
import { USE_MOCK } from '../api'
import { SORT_OPTIONS, STATUS_FILTER_OPTIONS } from '../labels'
import { useApplicants } from '../queries'
import type { ApplicantSort, ApplicantStatusFilter } from '../types'
import { ApplicantCard } from './ApplicantCard'
import { ApplicantDetailDrawer } from './ApplicantDetailDrawer'
import { TeamAssistantPanel } from './TeamAssistantPanel'

export function ApplicantsTab({ projectId }: { projectId: number }) {   // React 컴포넌트는 HTML을 돌려주는 함수.
  const [sort, setSort] = useState<ApplicantSort>('contribution')      // setSort(...)를 부르면 다시 그리고, sort = ...로 직접 대입하면 다시 그리지 않음. + 처음엔 기여도순
  const [status, setStatus] = useState<ApplicantStatusFilter>('PENDING')
  // 상세 서랍에 띄울 지원서 번호. null이면 닫힘
  const [openId, setOpenId] = useState<number | null>(null)

  const { data, isPending, isError, error } = useApplicants(projectId, sort, status)

  return (
    <Stack gap="md">
      {USE_MOCK && (    // 조건부 화면. A && <화면> = A가 참일 때만 그 화면을 보여줌.
        <Alert color="yellow" variant="light" py={6}>
          <Text size="xs">지금은 예시 데이터예요 (USE_MOCK=true). 실제 지원자를 보려면 api.ts에서 false로 바꿔요.</Text>
        </Alert>
      )}

      {/* 팀장 AI 도우미. 꺼져 있으면 아무것도 그리지 않는다. 답에 나온 지원자를 누르면 아래 상세 서랍이 열린다 */}
      {!USE_MOCK && <TeamAssistantPanel projectId={projectId} onOpenApplicant={setOpenId} />}

      <Group justify="space-between">
        <SegmentedControl
          size="xs"
          value={status}        // 지금 선택된 값
          onChange={(value) => setStatus(value as ApplicantStatusFilter)}   // 눌렀을 때 실행됨
          data={STATUS_FILTER_OPTIONS}  // 버튼 목록
        />
        <SegmentedControl
          size="xs"
          value={sort}
          onChange={(value) => setSort(value as ApplicantSort)} // Mantine이 그냥 string으로 줘서 "우리 타입이 맞다"고 알려 주는 것
          data={SORT_OPTIONS}
        />
      </Group>

      {data && (
        <Text size="sm" c="dimmed">
          지금 팀 커버리지 <b>{data.teamCoverage.score}</b>
          {data.teamCoverage.fullyCovered && ' · 요구 기술을 모두 충족한 팀이에요. 기여도 대신 매칭 점수로 비교해 주세요.'}
        </Text>
      )}

      {isPending && (   // 로딩 중이면 회색상자 2개
        <Stack gap="sm">
          <Skeleton h={96} radius="md" />
          <Skeleton h={96} radius="md" />
        </Stack>
      )}

      {isError && (     // 실패면 빨간 안내
        <Alert color="red" title={error.status === 403 ? '팀장만 볼 수 있어요' : '지원자를 불러오지 못했어요'}>
          {error.message}
        </Alert>
      )}

      {data && data.applicants.length === 0 && (    // 성공 했는데 0명이면 빈 안내
        <Text c="dimmed" ta="center" py="xl">
          {status === 'PENDING' ? '검토할 지원자가 아직 없어요.' : '해당하는 지원자가 없어요.'}
        </Text>
      )}

      {data?.applicants.map((item) => (
          // key = React가 카드 구분하는 이름표 (승인으로 빠질 때 다른 카드 안 꼬이게). 지원서 번호라 겹치지 않음
          // onOpen={setOpenId}: 카드에 "누르면 이 함수로 번호 알려 줘"라고 넘김
        <ApplicantCard key={item.applicationId} projectId={projectId} item={item} onOpen={setOpenId} />
      ))}

      <Text size="xs" c="dimmed" ta="center">
        {/* "참고용"만으로는 실력 서열처럼 느껴진다는 의견이 있어서, 기여도가 무엇인지를 직접 설명한다 (사용자 테스트 반영) */}
        기여도는 우리 팀 빈칸을 채우는 정도이며 실력 점수가 아닙니다.
      </Text>

      <ApplicantDetailDrawer projectId={projectId} applicationId={openId} onClose={() => setOpenId(null)} />
        {/* 서랍 = 오른쪽 상세 패널. openId가 null이면 닫힘, 번호면 그 지원서 상세로 열림. 닫으면 번호 비움 */}
    </Stack>
  )
}
