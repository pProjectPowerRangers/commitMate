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
  /** 목록 맨 위에 고정된 부스트 공고면 true → "상단 노출" 배지 (B-9). 목록 API 밖(마이페이지 등)에서는 항상 false */
  boosted: boolean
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

/**
 * POST /api/projects 요청 (B-1 백엔드: ProjectCreateRequest)
 * 서버 규칙: 분야 1~3개, 마감일 ≥ 오늘, 시작일 ≥ 마감일, 종료일 ≥ 시작일, 주당 1~40시간,
 * 역할·기술 중복 불가, 팀장 역할은 roles 중 하나, 필수 기술 1개 이상
 */
export type ProjectCreateRequest = {
  title: string
  description: string
  fields: ProjectField[]
  deadline: string // yyyy-MM-dd
  startDate: string
  endDate: string
  weeklyHours: number
  timeSlots: TimeSlot[]
  /** 팀장이 맡을 역할. roles 중 하나여야 하고, 그 역할의 1자리를 팀장이 채운다 */
  leaderRole: SkillCategory
  /** capacity는 팀장 포함 정원 (1~10) */
  roles: { role: SkillCategory; capacity: number }[]
  /** requiredLevel 1~4 */
  skills: { skillId: number; required: boolean; requiredLevel: number }[]
}

/** 등록 성공(201)하면 만들어진 프로젝트 상세를 그대로 돌려준다 */
export async function createProject(request: ProjectCreateRequest) {
  const { data } = await api.post<ProjectDetail>('/projects', request)
  return data
}

/** 상태 변경 응답 (B-6 ProjectStatusResponse). 마감할 때 자동 거절된 검토 중 지원서 수 */
export type ProjectStatusResult = { projectId: number; status: ProjectStatus; autoRejectedCount: number }

/**
 * 팀장이 상태를 바꾼다: CLOSED(마감, 모집 중일 때) · IN_PROGRESS(시작, 마감일 때) · COMPLETED(완료, 진행 중일 때).
 * 완료하면 팀원 전원 협업 온도 +0.2, 14일 동안 서로 평가할 수 있다 (B-8).
 * 실패: 403 PROJECT_012(팀장 아님), 409 PROJECT_011·PROJECT_014(순서가 안 맞음)
 */
export async function changeProjectStatus(projectId: number, status: Exclude<ProjectStatus, 'RECRUITING'>) {
  const { data } = await api.patch<ProjectStatusResult>(`/projects/${projectId}/status`, { status })
  return data
}

/**
 * PUT /api/projects/{id} 요청 (B-6 백엔드: ProjectUpdateRequest). 공고 전체를 이 내용으로 바꾼다.
 * 등록 요청과 같은데 leaderRole만 없다 (팀장 역할은 등록 때 정해지고 바꿀 수 없음)
 */
export type ProjectUpdateRequest = Omit<ProjectCreateRequest, 'leaderRole'>

/**
 * 공고 수정. 모집 중일 때만 된다. 성공하면 바뀐 상세를 돌려준다
 * (정원을 줄여서 모든 역할이 꽉 차면 서버가 바로 마감한다).
 * 실패: 403 PROJECT_012(팀장 아님), 409 PROJECT_011(모집 중 아님),
 * 지원자가 있는 역할을 지우거나 찬 자리보다 정원을 줄이면 서버 메시지대로 실패
 */
export async function updateProject(projectId: number, request: ProjectUpdateRequest) {
  const { data } = await api.put<ProjectDetail>(`/projects/${projectId}`, request)
  return data
}