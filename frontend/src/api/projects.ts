// 프로젝트 목록·상세 조회 API (B-2 백엔드: ProjectController)
// - GET /api/projects?keyword&field&skillIds&recruiting&page&size → PageResponse<ProjectSummary>
// - GET /api/projects/{projectId} → ProjectDetail
import { api } from './client'

export type ProjectField = 'WEB' | 'MOBILE' | 'AI' | 'DATA' | 'GAME' | 'INFRA' | 'IOT'
export type ProjectStatus = 'RECRUITING' | 'CLOSED' | 'IN_PROGRESS' | 'COMPLETED'
export type SkillCategory = 'BACKEND' | 'FRONTEND' | 'DEVOPS' | 'AI_DATA' | 'UI_UX' | 'PLANNING'
export type TimeSlot = 'WEEKDAY_DAY' | 'WEEKDAY_EVENING' | 'WEEKEND'

/** 목록 API 공통 페이지 응답 (page는 0부터) */
export type PageResponse<T> = {
  content: T[]
  page: number
  size: number
  totalElements: number
  totalPages: number
  hasNext: boolean
}

export type RoleSummary = { role: SkillCategory; capacity: number; remaining: number }
/** TODO(A-1 머지 후): 서버가 기술 이름을 주면 name 추가 */
export type SkillSummary = { skillId: number; required: boolean }

/** 목록 카드 한 장 */
export type ProjectSummary = {
  id: number
  leaderId: number
  title: string
  fields: ProjectField[]
  status: ProjectStatus
  deadline: string // yyyy-MM-dd
  startDate: string
  endDate: string
  weeklyHours: number
  createdAt: string
  totalRemaining: number
  roles: RoleSummary[]
  skills: SkillSummary[]
}

export type RoleDetail = RoleSummary & { filled: number }
export type SkillDetail = SkillSummary & { requiredLevel: number }
/** TODO(A-1 머지 후): 서버가 팀원 이름을 주면 추가 */
export type TeamMember = { userId: number; role: SkillCategory; leader: boolean; joinedAt: string }

export type ProjectDetail = {
  id: number
  leaderId: number
  title: string
  description: string
  fields: ProjectField[]
  deadline: string
  startDate: string
  endDate: string
  weeklyHours: number
  timeSlots: TimeSlot[]
  status: ProjectStatus
  createdAt: string
  roles: RoleDetail[]
  skills: SkillDetail[]
  members: TeamMember[]
}

/** 검색 조건. 비어 있는 값은 보내지 않는다 (서버는 빈 조건을 "조건 없음"으로 본다) */
export type ProjectSearch = {
  keyword?: string
  field?: ProjectField[]
  skillIds?: number[]
  recruiting?: boolean
  page?: number // 0부터
  size?: number
}

export const PROJECT_PAGE_SIZE = 12

export async function fetchProjects(search: ProjectSearch, signal?: AbortSignal) {
  const { data } = await api.get<PageResponse<ProjectSummary>>('/projects', {
    params: {
      keyword: search.keyword?.trim() || undefined,
      field: search.field?.length ? search.field : undefined,
      skillIds: search.skillIds?.length ? search.skillIds : undefined,
      recruiting: search.recruiting || undefined,
      page: search.page ?? 0,
      size: search.size ?? PROJECT_PAGE_SIZE,
    },
    // axios 기본값은 field[]=WEB&field[]=AI 라서 Spring이 못 읽는다 → field=WEB&field=AI 로 보낸다
    paramsSerializer: { indexes: null },
    signal,
  })
  return data
}

export async function fetchProject(projectId: number, signal?: AbortSignal) {
  const { data } = await api.get<ProjectDetail>(`/projects/${projectId}`, { signal })
  return data
}
