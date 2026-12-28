// 공고 초안 API (백엔드: ProjectDraftController). 소개 글을 보내면 분야·역할·요구 기술을 제안받는다
import { api } from './client'
import type { ProjectField, SkillCategory } from './projects'

export type ProjectDraft = {
  fields: ProjectField[]
  roles: { role: SkillCategory; capacity: number }[]
  skills: { skillId: number; name: string; required: boolean; requiredLevel: number }[]
}

/** 기능이 켜져 있는지. false면 버튼을 숨긴다 */
export async function fetchDraftEnabled(signal?: AbortSignal): Promise<boolean> {
  const { data } = await api.get<{ enabled: boolean }>('/ai/project-draft', { signal })
  return data.enabled
}

/** 초안 만들기 (몇 초 걸림, 저장 안 됨). 실패: 400(10자 미만), 503 AI_001(AI가 답하지 못함) */
export async function createDraft(description: string): Promise<ProjectDraft> {
  const { data } = await api.post<ProjectDraft>('/ai/project-draft', { description })
  return data
}
