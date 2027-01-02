// 협업 공간 API (백엔드 WorkspaceController) — 명세: docs/api/workspace.md
// 로그인 필요, 그 프로젝트 팀의 팀원(팀장 포함)만. 아니면 403 COLLAB_001.
// - GET    /api/workspaces                                → 내 협업 공간 목록 (팀원 2명 이상인 팀)
// - GET    /api/workspaces/{projectId}                    → 한눈에 보기 (팀원·링크·모임 시간·이번 주 출석·진행 단계·할 일)
// - POST   /api/workspaces/{projectId}/links              → 링크 추가 201
// - PUT    /api/workspaces/{projectId}/links/{linkId}     → 링크 수정 (제목·주소·카테고리 통째로)
// - DELETE /api/workspaces/{projectId}/links/{linkId}     → 링크 삭제 204 (팀원 누구나)
// - POST   /api/workspaces/{projectId}/link-categories      → 링크 카테고리 만들기 201
// - PUT    /api/workspaces/{projectId}/link-categories/{id} → 카테고리 이름 바꾸기
// - DELETE /api/workspaces/{projectId}/link-categories/{id} → 카테고리 삭제 204 (안의 링크는 미분류로)
// - POST   /api/workspaces/{projectId}/attendance         → 오늘 체크인 (이미 했으면 그 기록)
// - GET    /api/workspaces/{projectId}/availability       → 팀원 전원의 가능 시간
// - PUT    /api/workspaces/{projectId}/availability/me    → 내 가능 시간 저장 204
// - POST   /api/workspaces/{projectId}/meetings           → 모임 추가 201 (팀장만)
// - DELETE /api/workspaces/{projectId}/meetings/{id}      → 하루만(?skipDate=)·앞으로 모두 삭제 204 (팀장만)
// - PUT    /api/workspaces/{projectId}/progress           → 진행 단계 저장 (팀장만, 목록 전체 + 지금 단계)
// - POST   /api/workspaces/{projectId}/tasks              → 할 일 만들기 201 (팀원 누구나)
// - PUT    /api/workspaces/{projectId}/tasks/{taskId}     → 할 일 수정 (제목·담당자·마감일 통째로, 상태는 그대로)
// - PATCH  /api/workspaces/{projectId}/tasks/{taskId}     → 할 일 상태 바꾸기
// - DELETE /api/workspaces/{projectId}/tasks/{taskId}     → 할 일 삭제 204
import { api } from './client'
import type { ProjectStatus, SkillCategory } from './projects'

export type WorkspaceProject = { id: number; title: string; status: ProjectStatus; startDate: string; endDate: string }

export type WorkspaceMember = { userId: number; name: string; role: SkillCategory; leader: boolean }

/** categoryId = null이면 미분류 */
export type WorkspaceLink = { id: number; title: string; url: string; categoryId: number | null; createdBy: number }

export type LinkInput = { title: string; url: string; categoryId: number | null }

export type LinkCategory = { id: number; name: string }

/** 팀 모임 하나. dayOfWeek 월=0 ~ 일=6, [startHour, endHour) */
export type Meeting = {
  id: number
  dayOfWeek: number
  startHour: number
  endHour: number
  startsOn: string
  /** null = 계속 매주, startsOn과 같으면 한 번만 */
  endsOn: string | null
  /** 아직 안 끝난 가장 가까운 모임 날짜. null = 지난 기록 (달력에만 보인다) */
  nextDate: string | null
  /** 지금 가능 시간 기준으로 그 시간이 모두 되는 팀원 */
  attendeeIds: number[]
}

export type AttendanceRecord = { userId: number; date: string; checkedAt: string }

export type WeekAttendance = {
  /** 이번 주 월요일 (서울 기준) */
  weekStart: string
  today: string
  records: AttendanceRecord[]
}

/** 진행 단계 (F14). currentIndex는 0부터, 그보다 앞의 단계는 끝난 것으로 본다 */
export type Progress = { stages: string[]; currentIndex: number }

/** 할 일 상태 (F9). 보드의 열 순서와 같다 */
export type TaskStatus = 'TODO' | 'IN_PROGRESS' | 'DONE'

/** 할 일 한 개. 담당자 이름은 members에서 찾는다. 담당자·마감일이 없으면 null */
export type Task = {
  id: number
  title: string
  assigneeId: number | null
  dueDate: string | null
  status: TaskStatus
  createdBy: number
  /** 고칠 때 그대로 돌려보내는 번호. 그 사이 다른 팀원이 고쳤으면 서버가 409 COLLAB_013 */
  version: number
}

/** 할 일 만들기·수정에 보내는 내용. 담당자·마감일을 비우려면 null */
export type TaskInput = { title: string; assigneeId: number | null; dueDate: string | null }

export type Workspace = {
  project: WorkspaceProject
  myUserId: number
  leader: boolean
  members: WorkspaceMember[]
  links: WorkspaceLink[]
  /** 팀이 만든 링크 카테고리 (만든 순) */
  linkCategories: LinkCategory[]
  /** 남은 모임이 가까운 순으로 먼저, 지난 기록은 뒤에 */
  meetings: Meeting[]
  attendance: WeekAttendance
  /** 저장한 적 없는 팀은 기본 6단계, currentIndex 0 */
  progress: Progress
  /** 만든 순 */
  tasks: Task[]
}

export type WorkspaceSummary = {
  project: WorkspaceProject
  leader: boolean
  myRole: SkillCategory
  members: WorkspaceMember[]
  todayCheckedIn: number
  linkCount: number
  /** 남은 모임만, 가까운 순 */
  meetings: Meeting[]
  missingAvailabilityCount: number
}

export type MemberAvailability = { userId: number; name: string; leader: boolean; slots: string | null }

export const workspaceKeys = {
  list: ['workspaces'] as const,
  detail: (projectId: number) => ['workspaces', projectId] as const,
  availability: (projectId: number) => ['workspaces', projectId, 'availability'] as const,
}

export async function fetchMyWorkspaces(signal?: AbortSignal) {
  const { data } = await api.get<WorkspaceSummary[]>('/workspaces', { signal })
  return data
}

export async function fetchWorkspace(projectId: number, signal?: AbortSignal) {
  const { data } = await api.get<Workspace>(`/workspaces/${projectId}`, { signal })
  return data
}

export async function addLink(projectId: number, request: LinkInput) {
  const { data } = await api.post<WorkspaceLink>(`/workspaces/${projectId}/links`, request)
  return data
}

export async function editLink(projectId: number, linkId: number, request: LinkInput) {
  const { data } = await api.put<WorkspaceLink>(`/workspaces/${projectId}/links/${linkId}`, request)
  return data
}

export async function addLinkCategory(projectId: number, name: string) {
  const { data } = await api.post<LinkCategory>(`/workspaces/${projectId}/link-categories`, { name })
  return data
}

export async function renameLinkCategory(projectId: number, categoryId: number, name: string) {
  const { data } = await api.put<LinkCategory>(`/workspaces/${projectId}/link-categories/${categoryId}`, { name })
  return data
}

export async function deleteLinkCategory(projectId: number, categoryId: number) {
  await api.delete(`/workspaces/${projectId}/link-categories/${categoryId}`)
}

export async function deleteLink(projectId: number, linkId: number) {
  await api.delete(`/workspaces/${projectId}/links/${linkId}`)
}

export async function checkIn(projectId: number) {
  const { data } = await api.post<AttendanceRecord>(`/workspaces/${projectId}/attendance`)
  return data
}

export async function fetchAvailability(projectId: number, signal?: AbortSignal) {
  const { data } = await api.get<{ members: MemberAvailability[] }>(`/workspaces/${projectId}/availability`, { signal })
  return data.members
}

export async function saveMyAvailability(projectId: number, slots: string) {
  await api.put(`/workspaces/${projectId}/availability/me`, { slots })
}

/** weekly = false면 firstDate 한 번만. 시간을 바꾸려면 삭제하고 새로 추가한다 */
export async function createMeeting(
  projectId: number,
  request: { firstDate: string; startHour: number; endHour: number; weekly: boolean },
) {
  await api.post(`/workspaces/${projectId}/meetings`, request)
}

/** skipDate가 있으면 그날만 삭제하고, 없으면 앞으로의 모임을 모두 삭제한다 */
export async function removeMeeting(projectId: number, meetingId: number, skipDate: string | null) {
  await api.delete(`/workspaces/${projectId}/meetings/${meetingId}`, { params: skipDate ? { skipDate } : undefined })
}

export async function updateProgress(projectId: number, request: Progress) {
  const { data } = await api.put<Progress>(`/workspaces/${projectId}/progress`, request)
  return data
}

export async function addTask(projectId: number, request: TaskInput) {
  const { data } = await api.post<Task>(`/workspaces/${projectId}/tasks`, request)
  return data
}

/** version: 수정 창을 열 때 받은 할 일의 version (낙관적 락) */
export async function editTask(projectId: number, taskId: number, request: TaskInput & { version: number }) {
  const { data } = await api.put<Task>(`/workspaces/${projectId}/tasks/${taskId}`, request)
  return data
}

export async function changeTaskStatus(projectId: number, taskId: number, status: TaskStatus) {
  const { data } = await api.patch<Task>(`/workspaces/${projectId}/tasks/${taskId}`, { status })
  return data
}

export async function deleteTask(projectId: number, taskId: number) {
  await api.delete(`/workspaces/${projectId}/tasks/${taskId}`)
}