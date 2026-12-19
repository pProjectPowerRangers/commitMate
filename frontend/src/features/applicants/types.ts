// 지원자 API 응답 타입. docs/api/applicants.md 명세와 1:1로 맞춘다.
// 명세가 바뀌면 이 파일부터 고친다.
import type { CollabGoal, MeetingStyle } from '../../api/profile'
import type { SkillCategory } from '../../api/projects'

/** 지원서 상태 (백엔드 ApplicationStatus와 같음. CANCELED = 지원자가 스스로 취소) */
export type ApplicationStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'CANCELED'

/** 목록 필터로 고를 수 있는 상태. 취소한 지원서는 팀장에게 보여 줄 필요가 없어서 뺀다 */
export type ApplicantStatusFilter = Exclude<ApplicationStatus, 'CANCELED'>

/** 목록 정렬 기준 (서버가 정렬해서 내려줌) */
export type ApplicantSort = 'contribution' | 'match' | 'date'

/** 목록 카드 배지 */
export type ApplicantBadge = 'COVERED_BY_TEAM' | 'ROLE_FULL'    // 배지는 둘 중 하나

/** 상세 3색 역량 막대 색 */
export type SkillEffect = 'FILLS' | 'ALREADY_COVERED' | 'NO_GAIN'

/** 요구 기술 중요도 */
export type Importance = 'REQUIRED' | 'PREFERRED'

/** 목록 카드 태그 (필수 보유 · 시간대 일치 · 필수 미보유) */
export interface SkillSummary {
  /** 필수 기술 중 지원자 레벨 ≥ 요구 레벨. fills가 true면 화면에서 굵게 */
  requiredHave: { name: string; fills: boolean }[]
  /** 필수 기술 중 지원자 레벨 < 요구 레벨 (미보유 포함) */
  requiredMissing: string[]
  /** 선호 시간대가 프로젝트와 하나라도 겹치면 true */
  slotMatch: boolean
}

/** 목록 카드 한 줄 */
export interface ApplicantListItem {
  applicationId: number
  /** temperature: 협업 온도(B-8), 사용자 정보가 없으면 null */
  /** reviewCount: 받은 평가 수, weeklyHours: 주당 가능 시간. 사용자 정보가 없으면 null (사용자 테스트 반영) */
  applicant: { userId: number; nickname: string; temperature: number | null; reviewCount: number | null; weeklyHours: number | null }   // 객체 안에 객체
  /** code는 역할 enum("FRONTEND"). 화면 글자는 ROLE_LABELS[code]로 (name은 서버가 붙여 준 한국어, 예비용) */
  role: { roleId: number; code: SkillCategory; name: string }
  status: ApplicationStatus
  /** ISO-8601, +09:00 */
  appliedAt: string
  matchScore: number
  /** 팀 커버리지 100이거나 PENDING이 아니면 null */
  contribution: number | null
  summary: SkillSummary
  badges: ApplicantBadge[]
}

/** GET /api/projects/{projectId}/applicants 응답 */
export interface ApplicantList {
  projectId: number
  sort: ApplicantSort
  status: ApplicationStatus
  teamCoverage: { score: number; fullyCovered: boolean }
  applicants: ApplicantListItem[]
}

/** 상세 화면 요구 기술 한 줄 (3색 막대) */
export interface SkillComparison {
  skillId: number
  name: string
  importance: Importance      // 'REQUIRED' 또는 'PREFERRED'
  requiredLevel: number
  /** 0~4, 없으면 0 */
  applicantLevel: number
  /** 0~4, 지금 팀 최고 레벨 */
  teamMaxLevel: number
  /** PENDING이 아니면 null */
  effect: SkillEffect | null
}

/** GET /api/projects/{projectId}/applicants/{applicationId} 응답. 목록 한 줄 + 상세 필드 */
// Omit<ApplicantListItem, 'applicant' | 'role'>: ApplicantListItem 카드 모양에서 applicant, role 두 칸만 빼고 나머지를 그대로 가져옴.
// extends: 그걸 물려받음.
// 뺀 두 칸을 칸이 더 많은 버전으로 다시 넣음 + 상세에만 있는 칸을 더함
export interface ApplicantDetail extends Omit<ApplicantListItem, 'applicant' | 'role'> {
  /** temperature: 협업 온도(B), 기록 없으면 null */
  /** 아래는 12/19 사용자 테스트 반영. 표시만 하고 점수엔 안 넣는다. 안 채웠으면 null */
  applicant: {
    userId: number
    nickname: string
    temperature: number | null
    reviewCount: number | null
    weeklyHours: number | null
    githubUrl: string | null
    portfolioUrl: string | null
    collabGoal: CollabGoal | null
    meetingStyle: MeetingStyle | null
  }
  /** remaining: 그 역할 남은 자리 */
  role: { roleId: number; code: SkillCategory; name: string; remaining: number }
  motivation: string
  /** 매칭 점수 내역 (각 0~100). 합친 값은 matchScore */
  scores: { skill: number; interest: number; availability: number }
  /** PENDING이 아니면 null */
  coverage: { before: number; after: number } | null
  skills: SkillComparison[]
  /** 요구하지 않은 보유 기술. 표시만, 점수 미반영 */
  extraSkills: { skillId: number; name: string; level: number }[]
  /** 추천 이유 문장 (상세 전용) */
  reasons: string[]
}

/** GET .../ai-reason 응답. text = AI가 쓴 두 문장, 없으면 null (백엔드 AiReasonResponse) */
export interface AiReason {
  text: string | null
}

/** 승인·거절 직후 응답 (백엔드 ApplicationDecisionResponse) */
export interface ApplicationDecision {
  applicationId: number
  /** 처리한 지원서의 새 상태 */
  status: 'APPROVED' | 'REJECTED'
  /** 이번 승인으로 정원이 다 차면 CLOSED */
  projectStatus: 'RECRUITING' | 'CLOSED' | 'IN_PROGRESS' | 'COMPLETED'
  /** 마감되면서 자동으로 거절된 남은 지원서 수 */
  autoRejectedCount: number
}

/** 승인인지 거절인지 */
export type DecisionAction = 'approve' | 'reject'
