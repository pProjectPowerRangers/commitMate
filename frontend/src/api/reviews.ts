// 협업 온도·팀원 평가 API (B-8 백엔드: ReviewController, 명세 docs/api/reviews.md). 모두 로그인 필요.
// - POST /api/projects/{id}/reviews          → 팀원 평가하기 (완료 후 14일 안, 7일 이상 함께한 팀원만)
// - GET  /api/projects/{id}/reviews/targets  → 평가하기 화면: 나를 뺀 팀원과 각자 상태
// - GET  /api/users/me/review-requests       → 마이페이지 "평가할 팀원"
// - GET  /api/users/{userId}/temperature     → 프로필 협업 온도 (아쉬움은 본인에게만)
// - GET  /api/reviews/keywords               → 평가 키워드 목록 (문구는 서버가 관리)
import { api } from './client'
import type { SkillCategory } from './projects'

export type KeywordCount = { code: string; label: string; count: number }

export type Temperature = {
  userId: number
  /** 0.0~99.0, 처음 36.5 */
  temperature: number
  reviewCount: number
  /** 받은 평가 3건 미만 → "아직 협업 기록이 적어요" */
  fewReviews: boolean
  completedProjectCount: number
  /** 받은 칭찬 상위 3개 */
  topPraises: KeywordCount[]
  /** 받은 아쉬움 횟수. 본인 프로필일 때만 있고 남의 프로필이면 null */
  regrets: KeywordCount[] | null
}

export type KeywordGroup = 'ATTITUDE' | 'SKILL'

export type KeywordOptions = {
  praises: { code: string; label: string; group: KeywordGroup }[]
  regrets: { code: string; label: string }[]
  /** 칭찬·아쉬움 각각 최대 개수 (3) */
  maxPerKind: number
}

/** REVIEWABLE 평가 가능 · REVIEWED 이미 평가 · TOO_SHORT 함께한 기간 7일 미만 · CLOSED 평가 기간 아님 */
export type ReviewTargetStatus = 'REVIEWABLE' | 'REVIEWED' | 'TOO_SHORT' | 'CLOSED'

export type ReviewTargets = {
  projectId: number
  projectTitle: string
  open: boolean
  /** ISO-8601 +09:00, 완료 전이면 null */
  completedAt: string | null
  /** 평가 마감 (완료 + 14일), 완료 전이면 null */
  reviewDeadline: string | null
  targets: { userId: number; name: string | null; role: SkillCategory; leader: boolean; status: ReviewTargetStatus }[]
}

export type ReviewRequest = {
  projectId: number
  projectTitle: string
  /** ISO-8601 +09:00 */
  reviewDeadline: string
  /** 아직 평가하지 않은 팀원 수 */
  remaining: number
}

export type ReviewCreateRequest = { revieweeId: number; praises: string[]; regrets: string[] }

export async function fetchTemperature(userId: number, signal?: AbortSignal) {
  const { data } = await api.get<Temperature>(`/users/${userId}/temperature`, { signal })
  return data
}

export async function fetchKeywordOptions(signal?: AbortSignal) {
  const { data } = await api.get<KeywordOptions>('/reviews/keywords', { signal })
  return data
}

export async function fetchReviewTargets(projectId: number, signal?: AbortSignal) {
  const { data } = await api.get<ReviewTargets>(`/projects/${projectId}/reviews/targets`, { signal })
  return data
}

export async function fetchReviewRequests(signal?: AbortSignal) {
  const { data } = await api.get<ReviewRequest[]>('/users/me/review-requests', { signal })
  return data
}

/**
 * 평가 제출. 제출 후 수정·삭제할 수 없다.
 * 실패: 400 REVIEW_004~007, 403 REVIEW_003, 409 REVIEW_001(기간)·REVIEW_002(이미 평가)·REVIEW_008(7일 미만)
 */
export async function submitReview(projectId: number, request: ReviewCreateRequest) {
  await api.post(`/projects/${projectId}/reviews`, request)
}
