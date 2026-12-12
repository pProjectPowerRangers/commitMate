// 지원자 탭의 TanStack Query 훅. 화면은 여기 훅만 쓰고, 캐시 키도 여기서만 만든다.
import { notifications } from '@mantine/notifications'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { teamBalanceQueryKey } from '../../api/balance'
import { decideApplication, fetchAiReason, fetchApplicantDetail, fetchApplicants } from './api'
import type { ApplicantSort, ApplicantStatusFilter, DecisionAction } from './types'

/** 캐시 키. ['applicants', projectId]로 시작하는 건 전부 이 프로젝트 지원자 데이터 */
export const applicantKeys = {
  all: (projectId: number) => ['applicants', projectId] as const,
  list: (projectId: number, sort: ApplicantSort, status: ApplicantStatusFilter) =>
    ['applicants', projectId, 'list', sort, status] as const,   // 키가 다르면 따로 저장됨 → 정렬 바꿨다 돌아오면 저장된 목록을 바로 보여 주고(로딩 없음), 뒤에서 서버를 다시 불러 최신으로 갱신함 (staleTime 기본 0)
  detail: (projectId: number, applicationId: number) => ['applicants', projectId, 'detail', applicationId] as const,
  aiReason: (projectId: number, applicationId: number) => ['applicants', projectId, 'ai-reason', applicationId] as const,
}

export function useApplicants(projectId: number, sort: ApplicantSort, status: ApplicantStatusFilter) {
  return useQuery({
    queryKey: applicantKeys.list(projectId, sort, status),    // 저장할 칸
    queryFn: () => fetchApplicants(projectId, sort, status),    // 그 칸이 비었거나 오래됐을 때 부를 함수
    // 403(팀장 아님)·404는 화면 안에서 안내하므로 토스트를 띄우지 않는다
    meta: { handlesError: true },   // 공통 에러 토스트 끄고, "팀장만 볼 수 있어요" 띄움
  })
}

/** applicationId가 null이면(상세 닫힘) 요청하지 않는다 */
export function useApplicantDetail(projectId: number, applicationId: number | null) {
  return useQuery({
    queryKey: applicantKeys.detail(projectId, applicationId ?? 0),
    queryFn: () => fetchApplicantDetail(projectId, applicationId!), // ! = "null 아님을 내가 책임질게" (TS 검사 끔). enabled가 null일 땐 queryFn을 안 부르니까 안전
    enabled: applicationId !== null,    // (지원서)카드를 누르기 전(null)에는 아예 요청하지 않는다는 뜻
    meta: { handlesError: true },
  })
}

/**
 * AI 설명 (F5). 상세와 따로 불러서, 상세(점수·막대)는 먼저 보이고 AI 문장은 몇 초 뒤 채워진다.
 * - retry: false — 서버가 실패를 이미 text: null로 바꿔 주므로, 에러는 정말 드문 경우(403 등)뿐. 다시 시도해 봐야 같은 결과
 * - staleTime 5분 — 같은 지원자 서랍을 다시 열 때마다 AI를 부르지 않게 (비용·속도).
 *   승인·거절하면 아래 useDecideApplication이 ['applicants', projectId]를 통째로 무효화하므로 그때는 새로 만든다
 */
export function useApplicantAiReason(projectId: number, applicationId: number | null) {
  return useQuery({
    queryKey: applicantKeys.aiReason(projectId, applicationId ?? 0),
    queryFn: () => fetchAiReason(projectId, applicationId!),
    enabled: applicationId !== null,
    retry: false,
    staleTime: 5 * 60 * 1000,
    meta: { handlesError: true },   // 실패해도 토스트 없이 조용히 규칙 이유만 보여 줌
  })
}

/**
 * 승인·거절. 성공하든 실패하든 목록·상세·밸런스·프로젝트 상세를 다시 불러온다.
 * 실패해도 다시 부르는 이유: 409(APPLY_008 이미 처리됨, APPLY_009 동시 처리)는 화면이 오래된 것이라서.
 * 에러 토스트는 lib/queryClient.ts 공통 정책이 서버 message로 띄운다 (예: APPLY_014 "팀장만 ...")
 */
export function useDecideApplication(projectId: number) {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: ({ applicationId, action }: { applicationId: number; action: DecisionAction }) =>
      decideApplication(applicationId, action),
    onSuccess: (result) => {
      const verb = result.status === 'APPROVED' ? '승인했어요' : '거절했어요'
      const closed = result.projectStatus === 'CLOSED'
      notifications.show({
        color: result.status === 'APPROVED' ? 'teal' : 'gray',
        title: `지원을 ${verb}`,
        message: closed
          ? `모든 역할 정원이 차서 모집이 마감됐어요.${
              result.autoRejectedCount > 0 ? ` 검토 중이던 ${result.autoRejectedCount}명은 자동으로 거절됐어요.` : ''
            }`
          : '목록과 팀 밸런스를 새로 불러왔어요.',
      })
    },
    onSettled: () => {
      void queryClient.invalidateQueries({ queryKey: applicantKeys.all(projectId) })
      void queryClient.invalidateQueries({ queryKey: teamBalanceQueryKey(projectId) }) // 밸런스 탭(D-4)과 같은 키
      // 프로젝트 상세(역할별 남은 자리·모집 상태)도 바뀌었을 수 있다. 키는 B-3 ProjectDetailPage와 같게
      // (['projects', id]로 시작하는 키를 다 무효화하므로 위 밸런스 키도 사실 포함되지만, 의도를 보이려고 따로 적었다)
      void queryClient.invalidateQueries({ queryKey: ['projects', projectId] })
    },
  })
}
