// 팀장 AI 도우미 API (백엔드: TeamAssistantController)
import { api } from '../../api/client'

export type AssistantAnswer = {
  answer: string
  /** AI가 고른 도구로 무엇을 확인했는지, 순서대로 */
  steps: string[]
  /** 답에 나온 지원자. 숫자는 AI가 아니라 서버 계산값. contribution은 팀이 요구 기술을 다 채웠으면 null */
  applicants: {
    applicationId: number
    nickname: string
    roleName: string
    matchScore: number
    contribution: number | null
    coverageAfter: number
  }[]
  /** 비교한 조합 중 위 3개. 조합을 비교하지 않았으면 빈 배열 */
  combinations: { nicknames: string[]; coverageAfter: number }[]
}

/** 기능이 켜져 있는지. false면 질문 칸을 숨긴다 */
export async function fetchAssistantEnabled(projectId: number, signal?: AbortSignal): Promise<boolean> {
  const { data } = await api.get<{ enabled: boolean }>(`/projects/${projectId}/assistant`, { signal })
  return data.enabled
}

/** 질문하기 (몇 초 걸림). 실패: 403 APPLY_014(팀장 아님), 503 AI_002(AI가 답하지 못함) */
export async function askAssistant(projectId: number, question: string): Promise<AssistantAnswer> {
  const { data } = await api.post<AssistantAnswer>(`/projects/${projectId}/assistant`, { question })
  return data
}
