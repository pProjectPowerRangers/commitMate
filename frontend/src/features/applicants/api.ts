// 지원자 API 호출. 화면 컴포넌트는 이 함수들만 부르므로, 서버로 바꿀 때 화면 코드는 그대로 둔다.
// - 목록·상세(C-4 #71)·승인·거절(C-3)은 모두 서버에 있다. USE_MOCK=false면 진짜 서버를 부른다
// - USE_MOCK을 true로 바꾸면 서버 없이 목 데이터로 화면만 확인할 수 있다.
//   목 목록의 지원서 번호(300, 301)는 DB에 없으므로 목 모드에서는 승인·거절도 목 데이터 안에서만 처리한다
import { api } from '../../api/client'
import { decideMock, getMockDetail, getMockList } from './mock/applicants.mock'
import type {
  AiReason,
  ApplicantDetail,
  ApplicantList,
  ApplicantSort,
  ApplicantStatusFilter,
  ApplicationDecision,
  DecisionAction,
} from './types'

/** 서버 없이 화면만 볼 때만 true (C-4 #71 머지로 false) */
export const USE_MOCK = false

/** 서버 응답처럼 보이게 약간 늦게 돌려줌 (로딩 화면 확인용) */
const MOCK_DELAY_MS = 300

function delay<T>(value: T): Promise<T> {
  return new Promise((resolve) => setTimeout(() => resolve(value), MOCK_DELAY_MS))
}

/** GET /api/projects/{projectId}/applicants?sort=…&status=… — 목록 (서버가 정렬해서 내려줌) */
export async function fetchApplicants(
  projectId: number,
  sort: ApplicantSort,
  status: ApplicantStatusFilter,
): Promise<ApplicantList> {
  if (USE_MOCK) return delay(getMockList(projectId, sort, status))
  // api의 baseURL이 /api라서 경로는 /projects/...부터 쓴다. axios 응답에서 본문은 .data
  const response = await api.get<ApplicantList>(`/projects/${projectId}/applicants`, { params: { sort, status } })
  return response.data
}

/** GET /api/projects/{projectId}/applicants/{applicationId} — 상세 */
export async function fetchApplicantDetail(projectId: number, applicationId: number): Promise<ApplicantDetail> {
  if (USE_MOCK) return delay(getMockDetail(applicationId))
  const response = await api.get<ApplicantDetail>(`/projects/${projectId}/applicants/${applicationId}`)
  return response.data
}

/**
 * GET /api/projects/{projectId}/applicants/{applicationId}/ai-reason — AI 두 문장 설명 (F5)
 * text가 null이면 AI 설명 없음(꺼짐·실패). 목 모드에서는 서버가 없으니 항상 null
 */
export async function fetchAiReason(projectId: number, applicationId: number): Promise<AiReason> {
  if (USE_MOCK) return delay({ text: null })
  const response = await api.get<AiReason>(`/projects/${projectId}/applicants/${applicationId}/ai-reason`)
  return response.data
}

/** POST /api/applications/{applicationId}/approve 또는 /reject — 팀장만 (아니면 403 APPLY_014) */
export async function decideApplication(applicationId: number, action: DecisionAction): Promise<ApplicationDecision> {
  if (USE_MOCK) return delay(decideMock(applicationId, action))
  const response = await api.post<ApplicationDecision>(`/applications/${applicationId}/${action}`)
  return response.data
}
