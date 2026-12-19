// 목 데이터. docs/api/mock/applicants-sample.json, applicant-detail-sample.json 을 그대로 옮김.
// 서버 없이 화면만 볼 때(api.ts USE_MOCK=true) 쓰는 데이터.
import { ApiError } from '../../../api/errors'
import type {
  ApplicantDetail,
  ApplicantList,
  ApplicantListItem,
  ApplicantSort,
  ApplicantStatusFilter,
  ApplicationDecision,
  DecisionAction,
} from '../types' // 타입 가져오기

export const MOCK_LIST: ApplicantList = { // 이 데이터는 목록 응답 모양이어야 해!
  projectId: 12,
  sort: 'contribution',
  status: 'PENDING',
  teamCoverage: { score: 60, fullyCovered: false },
  applicants: [
    {
      applicationId: 301,
      applicant: { userId: 41, nickname: '지원자B', temperature: 36.5, reviewCount: 0, weeklyHours: 10 },
      role: { roleId: 22, code: 'FRONTEND', name: '프론트엔드' },
      status: 'PENDING',
      appliedAt: '2026-11-30T14:10:00+09:00',
      matchScore: 47,
      contribution: 100,
      summary: {
        requiredHave: [{ name: 'React', fills: true }],
        requiredMissing: ['Java', 'Spring Boot'],
        slotMatch: true,
      },
      badges: ['COVERED_BY_TEAM'],
    },
    {
      applicationId: 300,
      applicant: { userId: 40, nickname: '지원자A', temperature: 37.3, reviewCount: 3, weeklyHours: 6 },
      role: { roleId: 21, code: 'BACKEND', name: '백엔드' },
      status: 'PENDING',
      appliedAt: '2026-11-30T09:00:00+09:00',
      matchScore: 79,
      contribution: 13,
      summary: {
        requiredHave: [
          { name: 'Java', fills: false },
          { name: 'Spring Boot', fills: false },
        ],
        requiredMissing: ['React'],
        slotMatch: true,
      },
      badges: [],
    },
  ],
}

/** applicationId → 상세. 샘플은 B 하나뿐이라 A는 B 모양을 따라 만든 값 */
export const MOCK_DETAILS: Record<number, ApplicantDetail> = {
  301: {
    applicationId: 301,
    applicant: { userId: 41, nickname: '지원자B', temperature: 36.5, reviewCount: 0, weeklyHours: 10,
      githubUrl: 'https://github.com/doyun', portfolioUrl: null, collabGoal: 'PORTFOLIO', meetingStyle: 'HYBRID' },
    role: { roleId: 22, code: 'FRONTEND', name: '프론트엔드', remaining: 1 },
    status: 'PENDING',
    appliedAt: '2026-11-30T14:10:00+09:00',
    motivation: 'React로 사이드 프로젝트 두 번 해봤어요. 주말에 집중해서 참여할 수 있어요.',
    matchScore: 47,
    scores: { skill: 55, interest: 0, availability: 72 },
    contribution: 100,
    coverage: { before: 60, after: 100 },
    skills: [
      { skillId: 3, name: 'React', importance: 'REQUIRED', requiredLevel: 2, applicantLevel: 3, teamMaxLevel: 0, effect: 'FILLS' },
      { skillId: 1, name: 'Java', importance: 'REQUIRED', requiredLevel: 2, applicantLevel: 1, teamMaxLevel: 3, effect: 'ALREADY_COVERED' },
      { skillId: 2, name: 'Spring Boot', importance: 'REQUIRED', requiredLevel: 2, applicantLevel: 0, teamMaxLevel: 3, effect: 'ALREADY_COVERED' },
      { skillId: 4, name: 'Docker', importance: 'PREFERRED', requiredLevel: 2, applicantLevel: 2, teamMaxLevel: 0, effect: 'FILLS' },
    ],
    extraSkills: [{ skillId: 9, name: 'Kotlin', level: 2 }],
    summary: {
      requiredHave: [{ name: 'React', fills: true }],
      requiredMissing: ['Java', 'Spring Boot'],
      slotMatch: true,
    },
    reasons: ['팀에 부족한 필수 기술을 채워요: React', '팀에 부족한 우대 기술을 채워요: Docker'],
    badges: ['COVERED_BY_TEAM'],
  },
  300: {
    applicationId: 300,
    applicant: { userId: 40, nickname: '지원자A', temperature: null, reviewCount: null, weeklyHours: null,
      githubUrl: null, portfolioUrl: null, collabGoal: null, meetingStyle: null },
    role: { roleId: 21, code: 'BACKEND', name: '백엔드', remaining: 1 },
    status: 'PENDING',
    appliedAt: '2026-11-30T09:00:00+09:00',
    motivation: 'Spring Boot로 API 서버를 운영해 봤어요. 백엔드 구조를 같이 잡고 싶어요.',
    matchScore: 79,
    scores: { skill: 65, interest: 100, availability: 100 },
    contribution: 13,
    coverage: { before: 60, after: 65 },
    skills: [
      { skillId: 3, name: 'React', importance: 'REQUIRED', requiredLevel: 2, applicantLevel: 0, teamMaxLevel: 0, effect: 'NO_GAIN' },
      { skillId: 1, name: 'Java', importance: 'REQUIRED', requiredLevel: 2, applicantLevel: 4, teamMaxLevel: 3, effect: 'ALREADY_COVERED' },
      { skillId: 2, name: 'Spring Boot', importance: 'REQUIRED', requiredLevel: 2, applicantLevel: 4, teamMaxLevel: 3, effect: 'ALREADY_COVERED' },
      { skillId: 4, name: 'Docker', importance: 'PREFERRED', requiredLevel: 2, applicantLevel: 1, teamMaxLevel: 0, effect: 'FILLS' },
    ],
    extraSkills: [],
    summary: {
      requiredHave: [
        { name: 'Java', fills: false },
        { name: 'Spring Boot', fills: false },
      ],
      requiredMissing: ['React'],
      slotMatch: true,
    },
    reasons: [
      '우대 기술 레벨을 올려 줘요(요구 레벨엔 못 미쳐요): Docker',
      '가능 시간과 시간대가 프로젝트와 맞아요',
      '관심 분야가 프로젝트와 같아요',
    ],
    badges: [],
  },
}

// 서버 없이 화면만 볼 때(api.ts USE_MOCK=true) 쓰는 데이터.
/** 목 데이터 전용 정렬. 진짜 서버는 정렬해서 내려준다. 규칙은 docs/api/applicants.md 1장과 같다 */
function sortLikeServer(list: ApplicantListItem[], sort: ApplicantSort): ApplicantListItem[] {
  const byDate = (a: ApplicantListItem, b: ApplicantListItem) => a.appliedAt.localeCompare(b.appliedAt)
  const byMatch = (a: ApplicantListItem, b: ApplicantListItem) => b.matchScore - a.matchScore || byDate(a, b)
  const byContribution = (a: ApplicantListItem, b: ApplicantListItem) =>
    (b.contribution ?? 0) - (a.contribution ?? 0) || byMatch(a, b)

  const compare = sort === 'date' ? byDate : sort === 'match' ? byMatch : byContribution
  return [...list].sort(compare)
}

/** 목록: 상태로 거른 뒤 정렬. 승인·거절된 지원서는 서버처럼 기여도를 null로 */
export function getMockList(projectId: number, sort: ApplicantSort, status: ApplicantStatusFilter): ApplicantList {
  const filtered = MOCK_LIST.applicants
    .filter((item) => item.status === status)
    .map((item) => (item.status === 'PENDING' ? item : { ...item, contribution: null }))
  return { ...MOCK_LIST, projectId, sort, status, applicants: sortLikeServer(filtered, sort) }
}

/** 상세: 없는 번호면 서버처럼 404 */
export function getMockDetail(applicationId: number): ApplicantDetail {
  const detail = MOCK_DETAILS[applicationId]
  if (!detail) throw new ApiError(404, 'APPLY_001', '지원서를 찾을 수 없습니다.')
  return detail
}

/** 승인·거절: 목 데이터의 상태만 바꾼다. 이미 처리된 지원서면 서버처럼 409 APPLY_008 */
export function decideMock(applicationId: number, action: DecisionAction): ApplicationDecision {
  const item = MOCK_LIST.applicants.find((a) => a.applicationId === applicationId)
  const detail = MOCK_DETAILS[applicationId]
  if (!item || !detail) throw new ApiError(404, 'APPLY_001', '지원서를 찾을 수 없습니다.')
  if (item.status !== 'PENDING') throw new ApiError(409, 'APPLY_008', '이미 처리된 지원서입니다.')

  const status = action === 'approve' ? 'APPROVED' : 'REJECTED'
  item.status = status
  detail.status = status
  return { applicationId, status, projectStatus: 'RECRUITING', autoRejectedCount: 0 }
}
