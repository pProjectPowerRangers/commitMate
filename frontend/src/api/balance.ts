// 팀 밸런스 API (C-4) — 명세: docs/api/balance.md
// GET /api/projects/{projectId}/balance, 팀장 전용. 정렬·제안 문구는 서버가 정해서 내려준다.
import { mockTeamBalance } from '../mocks/balance'
import { api } from './client'

export type SkillImportance = 'REQUIRED' | 'PREFERRED'
export type SkillStatus = 'FULFILLED' | 'PARTIAL' | 'MISSING'
export type RoleStatus = 'OPEN' | 'FULL'
export type SuggestionType = 'SKILL_MISSING' | 'SKILL_PARTIAL' | 'ROLE_OPEN' | 'ALL_COVERED'

export type BalanceSkill = {
  skillId: number
  name: string
  importance: SkillImportance
  weight: number
  /** 1~4 */
  requiredLevel: number
  /** 0~4, 팀원 중 최고 레벨 (없으면 0) */
  teamMaxLevel: number
  /** 0~100 정수 */
  fulfillment: number
  status: SkillStatus
  /** 이 기술을 가진 팀원 (레벨 높은 순) */
  coveredBy: { userId: number; nickname: string; level: number }[]
}

export type BalanceRole = {
  roleId: number
  name: string
  capacity: number
  filled: number
  remaining: number
  status: RoleStatus
}

export type BalanceSuggestion = {
  type: SuggestionType
  /** skillId 또는 roleId. ALL_COVERED면 null */
  targetId: number | null
  /** 서버가 만든 문구. 화면은 그대로 표시한다 */
  message: string
}

export type TeamBalance = {
  projectId: number
  /** 요구 기술이 0개인 예외 데이터면 null → 커버리지 영역을 숨긴다 */
  coverage: { score: number; fullyCovered: boolean } | null
  /** 서버 정렬: 필수 먼저 → 부족한 것 먼저 → 이름순. 화면에서 다시 정렬하지 않는다 */
  skills: BalanceSkill[]
  /** 등록 순 */
  roles: BalanceRole[]
  /** 최대 3개, 서버 우선순위 순 */
  suggestions: BalanceSuggestion[]
  pendingApplicantCount: number
  /** ISO-8601 (+09:00) */
  calculatedAt: string
}

// TODO(C-4): 팀 밸런스 API가 main에 들어오면 false로 바꾸고 src/mocks/balance.ts를 지운다
/** true면 실제 API 대신 예시 데이터를 쓴다. 운영 빌드에서도 화면에 예시 데이터라는 안내를 띄운다 */
// export const IS_BALANCE_MOCK = true
export const IS_BALANCE_MOCK = false

export async function fetchTeamBalance(projectId: number, signal?: AbortSignal): Promise<TeamBalance> {
  if (IS_BALANCE_MOCK) return mockTeamBalance(projectId, signal)
  const { data } = await api.get<TeamBalance>(`/projects/${projectId}/balance`, { signal })
  return data
}

/** 승인·거절 뒤 이 키를 무효화하면 팀 밸런스를 다시 불러온다 (명세: 승인·거절 후 재호출) */
export const teamBalanceQueryKey = (projectId: number) => ['projects', projectId, 'balance'] as const
