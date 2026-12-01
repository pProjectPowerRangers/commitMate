// 지원자 API 호출. 지금은 목 데이터를 돌려주고, C-4 서버가 생기면 함수 안만 fetch로 바꾼다.
// 화면 컴포넌트는 이 함수들만 부르므로, 바꿀 때 화면 코드는 그대로 둔다.
import { MOCK_DETAILS, MOCK_LIST } from './mock/applicants.mock'
import type { ApplicantDetail, ApplicantList, ApplicantListItem, ApplicantSort } from './types'

/** 서버 응답처럼 보이게 약간 늦게 돌려줌 (로딩 화면 확인용) */
const MOCK_DELAY_MS = 300

function delay<T>(value: T): Promise<T> {
  return new Promise((resolve) => setTimeout(() => resolve(value), MOCK_DELAY_MS))
}

/**
 * 목 데이터 전용 정렬. 진짜 서버는 정렬해서 내려주므로 C-4 연결 후엔 지울 부분.
 * 규칙은 docs/api/applicants.md 1장과 같다.
 */
function sortLikeServer(list: ApplicantListItem[], sort: ApplicantSort): ApplicantListItem[] {
  const byDate = (a: ApplicantListItem, b: ApplicantListItem) => a.appliedAt.localeCompare(b.appliedAt)
  const byMatch = (a: ApplicantListItem, b: ApplicantListItem) => b.matchScore - a.matchScore || byDate(a, b)
  const byContribution = (a: ApplicantListItem, b: ApplicantListItem) =>
    (b.contribution ?? 0) - (a.contribution ?? 0) || byMatch(a, b)

  const compare = sort === 'date' ? byDate : sort === 'match' ? byMatch : byContribution
  return [...list].sort(compare)
}

/** GET /api/projects/{projectId}/applicants?sort=…&status=PENDING
 *  목록 가져오기!
 * */
export async function fetchApplicants(projectId: number, sort: ApplicantSort): Promise<ApplicantList> {
  // TODO(C-4): return apiClient.get(`/api/projects/${projectId}/applicants`, { params: { sort, status: 'PENDING' } })
  return delay({ ...MOCK_LIST, projectId, sort, applicants: sortLikeServer(MOCK_LIST.applicants, sort) })
}

/** GET /api/projects/{projectId}/applicants/{applicationId} */
export async function fetchApplicantDetail(projectId: number, applicationId: number): Promise<ApplicantDetail> {
  // TODO(C-4): return apiClient.get(`/api/projects/${projectId}/applicants/${applicationId}`)
  void projectId
  const detail = MOCK_DETAILS[applicationId]
  if (!detail) throw new Error('APPLICATION_NOT_FOUND')
  return delay(detail)
}
