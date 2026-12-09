// 지원하기 API (C-2 백엔드: ApplicationController, 이미 main에 있음)
import { api } from '../../api/client'
import type { SkillCategory } from '../../api/projects'

/** POST /api/projects/{projectId}/applications 요청. role은 서버 SkillCategory 값 ("BACKEND" 등) */
export interface ApplyRequest {
  role: SkillCategory
  motivation: string
}

/** 지원 직후 응답 (백엔드 ApplicationResponse) */
export interface ApplyResponse {
  applicationId: number
  projectId: number
  role: SkillCategory
  status: 'PENDING' | 'APPROVED' | 'REJECTED' | 'CANCELED'
  motivation: string
  appliedAt: string
}

export async function applyToProject(projectId: number, request: ApplyRequest): Promise<ApplyResponse> {
  const response = await api.post<ApplyResponse>(`/projects/${projectId}/applications`, request)
  return response.data
}
