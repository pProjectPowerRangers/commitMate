// 서버가 내려준 코드 값(영어 대문자)을 화면 글자로 바꾸는 표. 문구를 바꿀 땐 여기만 고친다.
import type { ApplicantBadge, ApplicantSort, ApplicantStatusFilter, ApplicationStatus, SkillEffect } from './types'

/** 정렬 버튼 순서와 글자 */
export const SORT_OPTIONS: { value: ApplicantSort; label: string }[] = [
  { value: 'contribution', label: '기여도순' },
  { value: 'match', label: '매칭순' },
  { value: 'date', label: '지원일순' },
] // 화면에선 이 배열을 돌면서 버튼 3개를 그림.

/** 상태 필터 순서와 글자 */
export const STATUS_FILTER_OPTIONS: { value: ApplicantStatusFilter; label: string }[] = [
  { value: 'PENDING', label: '검토 중' },
  { value: 'APPROVED', label: '승인함' },
  { value: 'REJECTED', label: '거절함' },
]

/** 카드에 붙는 상태 글자 + Mantine 색 이름 */
export const STATUS_BADGE: Record<ApplicationStatus, { label: string; color: string }> = {
  PENDING: { label: '검토 중', color: 'blue' },
  APPROVED: { label: '승인', color: 'teal' },
  REJECTED: { label: '거절', color: 'gray' },
  CANCELED: { label: '지원 취소', color: 'gray' },
}

/** 목록 카드 배지 글자 */
export const BADGE_LABEL: Record<ApplicantBadge, string> = {
  COVERED_BY_TEAM: '팀이 충족 중',
  ROLE_FULL: '정원 초과',
}

/** 상세 3색 막대: 글자 + 색 (색은 와이어프레임과 같음) */
export const EFFECT_STYLE: Record<SkillEffect, { label: string; color: string }> = {
  FILLS: { label: '채워 줌', color: '#2563EB' },        // 파랑
  ALREADY_COVERED: { label: '팀이 이미 충족', color: '#C9CCD1' },   // 회색
  NO_GAIN: { label: '둘 다 부족', color: '#EA8A2E' },   // 주황
}

/** 레벨 최댓값 (막대 길이 계산용) */
export const MAX_LEVEL = 4

/** "2026-11-30T14:10:00+09:00" → "11/30 14:10" */
export function formatAppliedAt(iso: string): string {  // new Date(iso): 글자를 날짜 객체로 바꿈
  const d = new Date(iso)
  const pad = (n: number) => String(n).padStart(2, '0') // 숫자를 2자리로 맞춤
  return `${d.getMonth() + 1}/${d.getDate()} ${pad(d.getHours())}:${pad(d.getMinutes())}`     // 백틱 문자열에 ${}로 값을 끼워 넣
}
