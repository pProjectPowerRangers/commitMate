// 지원자 API 호출. 화면 컴포넌트는 이 함수들만 부르므로, 서버로 바꿀 때 화면 코드는 그대로 둔다.
// - 목록·상세(C-4)는 아직 서버에 없어서 USE_MOCK이 true인 동안 목 데이터를 돌려준다
// - 승인·거절(C-3)은 서버에 이미 있다. 단 목 목록의 지원서 번호(300, 301)는 DB에 없으므로
//   목 모드에서는 승인·거절도 목 데이터 안에서만 처리한다 (화면 흐름 확인용)
import { api } from '../../api/client'
import { decideMock, getMockDetail, getMockList } from './mock/applicants.mock'
import type {
  ApplicantDetail,
  ApplicantList,
  ApplicantSort,
  ApplicantStatusFilter,
  ApplicationDecision,
  DecisionAction,
} from './types'

/** C-4 백엔드가 머지되면 false로 바꾸고, mock 폴더와 아래 delay를 지운다 */
export const USE_MOCK = true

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

/** POST /api/applications/{applicationId}/approve 또는 /reject — 팀장만 (아니면 403 APPLY_014) */
export async function decideApplication(applicationId: number, action: DecisionAction): Promise<ApplicationDecision> {
  if (USE_MOCK) return delay(decideMock(applicationId, action))
  const response = await api.post<ApplicationDecision>(`/applications/${applicationId}/${action}`)
  return response.data
}
