// 협업 달력 (F16) 계산. 날짜는 서버 형식 문자열("2026-12-15")로 다룬다.
// 같은 형식끼리는 문자열 비교로 앞뒤를 알 수 있고, Date는 UTC로만 써서 시간대 때문에 하루 밀리는 일이 없다

/** 달 하나. month는 1~12 */
export type MonthKey = { year: number; month: number }

/** 칸 하나 */
export type CalendarCell = {
  date: string // "2026-12-15"
  inMonth: boolean // 이번 달 날짜인가 (앞뒤 달 날짜로 채운 칸이면 false)
  dayOfWeek: number // 월=0 ~ 일=6 (일정 맞추기·모임 시간과 같은 기준)
}

const pad = (n: number) => String(n).padStart(2, '0')
const toDateKey = (d: Date) => `${d.getUTCFullYear()}-${pad(d.getUTCMonth() + 1)}-${pad(d.getUTCDate())}`

/** "2026-12-14" + n일 → "2026-12-15" */
export function addDays(date: string, days: number) {
  const [y, m, d] = date.split('-').map(Number)
  return toDateKey(new Date(Date.UTC(y, m - 1, d + days)))
}

/** "2026-12-15" → 그 날짜가 속한 달 */
export function monthOf(date: string): MonthKey {
  const [year, month] = date.split('-').map(Number)
  return { year, month }
}

/** 앞뒤 달로 이동 (delta -1 = 이전 달, +1 = 다음 달). 12월 다음은 다음 해 1월 */
export function shiftMonth({ year, month }: MonthKey, delta: number): MonthKey {
  const index = year * 12 + (month - 1) + delta
  return { year: Math.floor(index / 12), month: (index % 12) + 1 }
}

/** 월요일부터 시작하는 달력 칸. 항상 6주(42칸)라 달을 넘겨도 달력 높이가 같다 */
export function monthCells({ year, month }: MonthKey): CalendarCell[] {
  const first = new Date(Date.UTC(year, month - 1, 1))
  const firstDayOfWeek = (first.getUTCDay() + 6) % 7 // getUTCDay는 일=0이라 월=0으로 바꾼다
  return Array.from({ length: 42 }, (_, i) => {
    const date = new Date(Date.UTC(year, month - 1, 1 - firstDayOfWeek + i)) // 0일·32일처럼 넘쳐도 Date가 알아서 앞뒤 달로 넘긴다
    return { date: toDateKey(date), inMonth: date.getUTCMonth() === month - 1, dayOfWeek: i % 7 }
  })
}

/** from ~ to 안의 날짜인가 (양 끝 포함) */
export function isBetween(date: string, from: string, to: string) {
  return from <= date && date <= to
}