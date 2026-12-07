// 목 데이터. docs/api/mock/applicants-sample.json, applicant-detail-sample.json 을 그대로 옮김.
// C-4 백엔드 API가 생기면 api.ts가 이 파일 대신 서버를 부른다.
import type { ApplicantDetail, ApplicantList } from '../types'   // 타입 가져오기

export const MOCK_LIST: ApplicantList = { // 이 데이터는 목록 응답 모양이어야 해!
  projectId: 12,
  sort: 'contribution',
  status: 'PENDING',
  teamCoverage: { score: 60, fullyCovered: false },
  applicants: [
    {
      applicationId: 301,
      applicant: { userId: 41, nickname: '지원자B' },
      role: { roleId: 22, name: '프론트엔드' },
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
      applicant: { userId: 40, nickname: '지원자A' },
      role: { roleId: 21, name: '백엔드' },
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
    applicant: { userId: 41, nickname: '지원자B', temperature: 36.5 },
    role: { roleId: 22, name: '프론트엔드', remaining: 1 },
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
    extraSkills: [{ name: 'Kotlin', level: 2 }],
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
    applicant: { userId: 40, nickname: '지원자A', temperature: null },
    role: { roleId: 21, name: '백엔드', remaining: 1 },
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
