// 팀 밸런스 목 데이터 — C-4 API가 나오기 전까지 화면을 만들고 확인하는 용도.
// sample은 docs/api/mock/balance-sample.json을 그대로 옮긴 것이다 (명세 예시와 같은 상황, 커버리지 60).
// 개발 모드에서는 주소 뒤에 &balanceMock=partial | all-covered | no-skills | forbidden | error 를 붙여 다른 경우를 볼 수 있다.
// all-covered·partial·no-skills의 문구와 수치는 화면 확인용으로 만든 예시이며 서버 확정값이 아니다.
import type { TeamBalance } from '../api/balance'
import { ApiError } from '../api/errors'

const sample: Omit<TeamBalance, 'projectId'> = {
  coverage: { score: 60, fullyCovered: false },
  skills: [
    { skillId: 3, name: 'React', importance: 'REQUIRED', weight: 3, requiredLevel: 2, teamMaxLevel: 0, fulfillment: 0, status: 'MISSING', coveredBy: [] },
    { skillId: 1, name: 'Java', importance: 'REQUIRED', weight: 3, requiredLevel: 2, teamMaxLevel: 3, fulfillment: 100, status: 'FULFILLED', coveredBy: [{ userId: 7, nickname: '팀장현서', level: 3 }] },
    { skillId: 2, name: 'Spring Boot', importance: 'REQUIRED', weight: 3, requiredLevel: 2, teamMaxLevel: 3, fulfillment: 100, status: 'FULFILLED', coveredBy: [{ userId: 7, nickname: '팀장현서', level: 3 }] },
    { skillId: 4, name: 'Docker', importance: 'PREFERRED', weight: 1, requiredLevel: 2, teamMaxLevel: 0, fulfillment: 0, status: 'MISSING', coveredBy: [] },
  ],
  roles: [
    { roleId: 21, name: '백엔드', capacity: 2, filled: 1, remaining: 1, status: 'OPEN' },
    { roleId: 22, name: '프론트엔드', capacity: 1, filled: 0, remaining: 1, status: 'OPEN' },
  ],
  suggestions: [
    { type: 'SKILL_MISSING', targetId: 3, message: '필수 기술 React가 비어 있어요. React 레벨 2 이상 지원자를 먼저 검토해 보세요.' },
    { type: 'ROLE_OPEN', targetId: 22, message: '프론트엔드 자리가 1개 남았어요.' },
    { type: 'SKILL_MISSING', targetId: 4, message: '우대 기술 Docker를 가진 팀원이 없어요.' },
  ],
  pendingApplicantCount: 2,
  calculatedAt: '2026-12-01T10:00:00+09:00',
}

const partial: Omit<TeamBalance, 'projectId'> = {
  ...sample,
  coverage: { score: 85, fullyCovered: false },
  skills: [
    { skillId: 3, name: 'React', importance: 'REQUIRED', weight: 3, requiredLevel: 3, teamMaxLevel: 2, fulfillment: 67, status: 'PARTIAL', coveredBy: [{ userId: 9, nickname: '프론트서연', level: 2 }] },
    { skillId: 1, name: 'Java', importance: 'REQUIRED', weight: 3, requiredLevel: 2, teamMaxLevel: 3, fulfillment: 100, status: 'FULFILLED', coveredBy: [{ userId: 7, nickname: '팀장현서', level: 3 }] },
    { skillId: 2, name: 'Spring Boot', importance: 'REQUIRED', weight: 3, requiredLevel: 2, teamMaxLevel: 3, fulfillment: 100, status: 'FULFILLED', coveredBy: [{ userId: 7, nickname: '팀장현서', level: 3 }, { userId: 9, nickname: '프론트서연', level: 1 }] },
    { skillId: 4, name: 'Docker', importance: 'PREFERRED', weight: 1, requiredLevel: 2, teamMaxLevel: 1, fulfillment: 50, status: 'PARTIAL', coveredBy: [{ userId: 9, nickname: '프론트서연', level: 1 }] },
  ],
  roles: [
    { roleId: 21, name: '백엔드', capacity: 2, filled: 1, remaining: 1, status: 'OPEN' },
    { roleId: 22, name: '프론트엔드', capacity: 1, filled: 1, remaining: 0, status: 'FULL' },
  ],
  suggestions: [
    { type: 'SKILL_PARTIAL', targetId: 3, message: '필수 기술 React가 요구 레벨 3보다 낮아요 (팀 최고 2).' },
    { type: 'ROLE_OPEN', targetId: 21, message: '백엔드 자리가 1개 남았어요.' },
    { type: 'SKILL_PARTIAL', targetId: 4, message: '우대 기술 Docker가 요구 레벨 2보다 낮아요 (팀 최고 1).' },
  ],
  pendingApplicantCount: 1,
}

const allCovered: Omit<TeamBalance, 'projectId'> = {
  ...sample,
  coverage: { score: 100, fullyCovered: true },
  skills: sample.skills.map((skill) => ({
    ...skill,
    teamMaxLevel: Math.max(skill.requiredLevel, skill.teamMaxLevel),
    fulfillment: 100,
    status: 'FULFILLED',
    coveredBy: skill.coveredBy.length > 0 ? skill.coveredBy : [{ userId: 9, nickname: '프론트서연', level: skill.requiredLevel }],
  })),
  roles: sample.roles.map((role) => ({ ...role, filled: role.capacity, remaining: 0, status: 'FULL' })),
  suggestions: [{ type: 'ALL_COVERED', targetId: null, message: '필요한 기술과 역할이 모두 채워졌어요.' }],
  pendingApplicantCount: 0,
}

const noSkills: Omit<TeamBalance, 'projectId'> = {
  ...sample,
  coverage: null,
  skills: [],
  suggestions: [],
}

const variants = { sample, partial, 'all-covered': allCovered, 'no-skills': noSkills }

/** 에러 화면 확인용 (명세 3. 에러) */
const errors: Record<string, () => ApiError> = {
  forbidden: () => new ApiError(403, 'NOT_PROJECT_LEADER', '팀장만 볼 수 있어요.'),
  error: () => new ApiError(500, 'HTTP_500', '요청을 처리하지 못했어요.'),
}

function pickVariantName(): string | null {
  if (!import.meta.env.DEV) return null
  return new URLSearchParams(window.location.search).get('balanceMock')
}

/** 네트워크 요청처럼 잠깐 기다렸다가 돌려준다 (로딩 상태 확인용). 화면 이동으로 취소되면 중단한다 */
export function mockTeamBalance(projectId: number, signal?: AbortSignal): Promise<TeamBalance> {
  const name = pickVariantName()
  const variant = variants[name as keyof typeof variants] ?? sample
  const data: TeamBalance = { ...structuredClone(variant), projectId }
  const makeError = name ? errors[name] : undefined
  return new Promise((resolve, reject) => {
    const timer = setTimeout(() => (makeError ? reject(makeError()) : resolve(data)), 400)
    signal?.addEventListener('abort', () => {
      clearTimeout(timer)
      reject(signal.reason)
    })
  })
}
