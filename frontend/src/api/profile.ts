// 프로필·기술 검색 API (백엔드: UserController, SkillController, PR #92)
import { api } from './client'
import type { ProjectField, SkillCategory, TimeSlot } from './projects'

/** 기술 하나 (GET /api/skills 응답의 한 줄) */
export type SkillOption = {
    id: number
    name: string
    category: SkillCategory
}

/** 프로필 안의 보유 기술 하나 */
export type ProfileSkill = {
    skillId: number
    name: string
    category: SkillCategory
    level: number // 1~4
}

/** 프로필 응답 (서버 ProfileResponse와 같은 모양, 이메일은 없음) */
export type Profile = {
    userId: number
    name: string
    major: string | null
    grade: number | null
    intro: string | null
    githubUrl: string | null
    preferredRole: SkillCategory | null
    weeklyHours: number | null // 가입 직후엔 null
    timeSlots: TimeSlot[]
    interests: ProjectField[]
    skills: ProfileSkill[]
    profileComplete: boolean // 기술 1개 이상 + 주당 시간 + 시간대 1개 이상이면 true
}

/** 프로필 수정 요청. 편집 화면 값을 통째로 보낸다 */
export type ProfileUpdateRequest = {
    major: string | null
    grade: number | null
    intro: string | null
    githubUrl: string | null
    preferredRole: SkillCategory | null
    weeklyHours: number | null // 필수 (null이면 서버가 400)
    timeSlots: TimeSlot[] // 1개 이상 필수
    interests: ProjectField[]
    skills: { skillId: number; level: number }[] // 최대 20개
}

/** 내 프로필 조회. 로그인 안 했으면 401 */
export async function fetchMyProfile(signal?: AbortSignal): Promise<Profile> {
    const { data } = await api.get<Profile>('/users/me/profile', { signal })
    return data
}

/** 다른 사람 프로필 조회. 없는 번호면 404 USER_003 */
export async function fetchUserProfile(userId: number, signal?: AbortSignal): Promise<Profile> {
    const { data } = await api.get<Profile>(`/users/${userId}`, { signal })
    return data
}

/**
 * 내 프로필 수정. 바뀐 프로필이 그대로 돌아온다.
 * 실패: 400 COMMON_001(검증, "weeklyHours: ..."), 400 USER_002(중복 기술), 400 USER_004(없는 기술)
 */
export async function updateMyProfile(request: ProfileUpdateRequest): Promise<Profile> {
    const { data } = await api.put<Profile>('/users/me/profile', request)
    return data
}

/** 기술 검색. 검색어가 비면 전체 목록 */
export async function searchSkills(keyword: string, signal?: AbortSignal): Promise<SkillOption[]> {
    const trimmed = keyword.trim()
    const { data } = await api.get<SkillOption[]>('/skills', {
        params: trimmed === '' ? {} : { keyword: trimmed }, // 빈 검색어면 ?keyword= 자체를 안 붙인다
        signal, // 빠르게 타이핑할 때 이전 요청을 취소하려고
    })
    return data
}