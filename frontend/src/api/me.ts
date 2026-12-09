// 마이페이지 API (D-5 백엔드: MyPageController). 로그인 필요, 사용자는 토큰으로 정해진다.
// - GET /api/users/me/projects     → 내가 만든 프로젝트 (목록 카드와 같은 모양, 최신 등록순)
// - GET /api/users/me/applications → 내 지원 내역 (취소·거절 포함, 최근 지원 먼저)
// - GET /api/users/me/teams        → 소속 팀 (내가 팀장인 팀 포함, 최근 합류 먼저)
// - DELETE /api/applications/{id}  → 검토 중인 내 지원서 취소 (C-2 API, 204. 사용자는 토큰으로 정해짐: #83)
import { api } from './client'
import type { ProjectStatus, ProjectSummary, SkillCategory } from './projects'

export type ApplicationStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'CANCELED'

export type MyApplication = {
  applicationId: number
  project: { id: number; title: string; status: ProjectStatus; deadline: string }
  role: SkillCategory
  status: ApplicationStatus
  /** ISO-8601, +09:00 */
  appliedAt: string
}

export type MyTeam = {
  teamId: number
  project: { id: number; title: string; status: ProjectStatus; startDate: string; endDate: string }
  myRole: SkillCategory
  leader: boolean
  /** ISO-8601, +09:00 */
  joinedAt: string
  /** 팀장 포함 현재 팀원 수 */
  memberCount: number
}

export async function fetchMyProjects(signal?: AbortSignal) {
  const { data } = await api.get<ProjectSummary[]>('/users/me/projects', { signal })
  return data
}

export async function fetchMyApplications(signal?: AbortSignal) {
  const { data } = await api.get<MyApplication[]>('/users/me/applications', { signal })
  return data
}

/** 검토 중(PENDING)인 내 지원서를 취소한다. 이미 처리된 지원서면 409 APPLY_008 */
export async function cancelApplication(applicationId: number) {
  await api.delete(`/applications/${applicationId}`)
}

export async function fetchMyTeams(signal?: AbortSignal) {
  const { data } = await api.get<MyTeam[]>('/users/me/teams', { signal })
  return data
}
