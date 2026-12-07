// 서버 날짜(yyyy-MM-dd)는 시간대 없는 "그날"이라 로컬 자정 기준으로 비교한다.
// new Date('2026-12-10')은 UTC 자정으로 해석돼서 쓰지 않는다.

function parseLocalDate(value: string): Date {
  const [y, m, d] = value.split('-').map(Number)
  return new Date(y, m - 1, d)
}

/** 오늘부터 그날까지 남은 일수 (오늘 = 0, 지났으면 음수) */
export function daysUntil(value: string, today: Date = new Date()): number {
  const start = new Date(today.getFullYear(), today.getMonth(), today.getDate())
  return Math.round((parseLocalDate(value).getTime() - start.getTime()) / 86_400_000)
}

/** "D-3", "D-Day", "마감" */
export function dDayLabel(value: string): string {
  const days = daysUntil(value)
  if (days < 0) return '마감'
  if (days === 0) return 'D-Day'
  return `D-${days}`
}

/** "12.10" (올해가 아니면 "2027.01.10") */
export function shortDate(value: string): string {
  const date = parseLocalDate(value)
  const mm = String(date.getMonth() + 1).padStart(2, '0')
  const dd = String(date.getDate()).padStart(2, '0')
  return date.getFullYear() === new Date().getFullYear() ? `${mm}.${dd}` : `${date.getFullYear()}.${mm}.${dd}`
}
