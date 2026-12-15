// 홈 추천 API (C-11) — 명세: docs/api/recommended.md
// GET /api/projects/recommended, 로그인 필수 (토큰 없으면 401 AUTH_001)
import { api } from '../../api/client'
import type { ProjectSummary } from '../../api/projects'

export interface RecommendedItem {
  /** 목록 카드와 같은 모양 */
  project: ProjectSummary
  /** 0~100 */
  matchScore: number
  /** 0~100. 팀이 요구 기술을 다 채웠으면 null */
  contribution: number | null
  /** 가장 중요한 추천 이유 한 문장 (없으면 null) */
  reason: string | null
}

export interface RecommendedProjects {
  /** 보유 기술이 없으면 false → 프로필 안내 */
  hasSkills: boolean
  /** 최대 5개, 서버가 정한 순서 그대로 (기여도 → 매칭 점수 → 마감 빠른 순) */
  projects: RecommendedItem[]
}

export async function fetchRecommended(signal?: AbortSignal) {
  const response = await api.get<RecommendedProjects>('/projects/recommended', { signal })
  return response.data
}
