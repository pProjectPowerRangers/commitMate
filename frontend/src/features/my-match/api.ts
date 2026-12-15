// 내 매칭 미리보기 API (C-9) — 명세: docs/api/my-match.md
// GET /api/projects/{projectId}/my-match, 로그인 필수 (토큰 없으면 401 AUTH_001)
import { api } from '../../api/client'
import type { SkillComparison, SkillSummary } from '../applicants/types'

/** 보는 사람과 프로젝트의 관계. 팀원·팀장은 기여도·커버리지가 null */
export type MatchViewer = 'CANDIDATE' | 'MEMBER' | 'LEADER'

export interface MyMatch {
  projectId: number
  viewer: MatchViewer
  /** 보유 기술이 하나도 없으면 false → "프로필에 기술을 등록해 주세요" */
  hasSkills: boolean
  /** 0~100 */
  matchScore: number
  scores: { skill: number; interest: number; availability: number }
  /** 팀원·팀장이거나 팀이 요구 기술을 다 채웠으면 null */
  contribution: number | null
  teamFullyCovered: boolean
  /** 지금 팀 → 내가 합류하면. CANDIDATE가 아니면 null */
  coverage: { before: number; after: number } | null
  /** 지원자 상세와 같은 모양 → SkillCompareRow 재사용 */
  skills: SkillComparison[]
  summary: SkillSummary
  reasons: string[]
}

export async function fetchMyMatch(projectId: number, signal?: AbortSignal) {
  const response = await api.get<MyMatch>(`/projects/${projectId}/my-match`, { signal })
  return response.data
}
