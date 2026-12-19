// 공고 "지원 전 질문" API (12/19 사용자 테스트 반영. 백엔드: ProjectQuestionController)
import { api } from './client'

/** 질문 한 개. 시각은 "+09:00"까지 붙은 문자열 */
export type ProjectQuestion = {
  questionId: number
  content: string
  askerName: string | null // 탈퇴 등으로 없으면 null
  createdAt: string
  answer: string | null // 팀장이 아직 답 안 했으면 null
  answeredAt: string | null
}

/** 질문 목록 (로그인 없이 볼 수 있음, 최근 질문이 위) */
export async function fetchQuestions(projectId: number, signal?: AbortSignal): Promise<ProjectQuestion[]> {
  const { data } = await api.get<ProjectQuestion[]>(`/projects/${projectId}/questions`, { signal })
  return data
}

/** 질문 남기기 (로그인 필요, 300자까지). 실패: 400 COMMON_001(빈 칸·글자 수), 404 PROJECT_001 */
export async function askQuestion(projectId: number, content: string): Promise<ProjectQuestion> {
  const { data } = await api.post<ProjectQuestion>(`/projects/${projectId}/questions`, { content })
  return data
}

/** 답 달기 (팀장만). 실패: 403 PROJECT_019(팀장 아님), 404 PROJECT_018(없는 질문) */
export async function answerQuestion(projectId: number, questionId: number, answer: string): Promise<ProjectQuestion> {
  const { data } = await api.put<ProjectQuestion>(`/projects/${projectId}/questions/${questionId}/answer`, { answer })
  return data
}
