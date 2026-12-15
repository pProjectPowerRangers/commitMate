// 일정 맞추기 계산. 가능 시간 slots는 '0'/'1' 105글자 (서버 MemberAvailability와 같은 규칙):
// 요일 7개(월=0) × 9~23시 15칸, 칸 번호 = 요일 × 15 + (시 − 9). 한 칸은 그 시각부터 1시간.
import type { TimeSlot } from '../api/projects'

export const DAY_LABELS = ['월', '화', '수', '목', '금', '토', '일'] as const
export const FIRST_HOUR = 9
export const HOURS = 15
export const DAYS = 7
export const SLOT_LENGTH = DAYS * HOURS
export const HOUR_LIST = Array.from({ length: HOURS }, (_, i) => FIRST_HOUR + i)

export const EMPTY_SLOTS = '0'.repeat(SLOT_LENGTH)

export const slotIndex = (day: number, hour: number) => day * HOURS + (hour - FIRST_HOUR)

export function isOn(slots: string | null | undefined, day: number, hour: number) {
  return !!slots && slots[slotIndex(day, hour)] === '1'
}

/** day의 [start, end) 시간을 모두 비워 뒀는지 */
export function covers(slots: string | null | undefined, day: number, start: number, end: number) {
  for (let hour = start; hour < end; hour++) if (!isOn(slots, day, hour)) return false
  return true
}

/** "목 20:00 ~ 22:00" */
export function formatRange(day: number, start: number, end: number) {
  return `${DAY_LABELS[day]} ${pad(start)}:00 ~ ${pad(end)}:00`
}

/** "목 20~22시" (짧은 표기) */
export function formatRangeShort(day: number, start: number, end: number) {
  return `${DAY_LABELS[day]} ${start}~${end}시`
}

const pad = (n: number) => String(n).padStart(2, '0')

/**
 * 프로필 시간대(평일 낮·평일 저녁·주말)를 주간 표로 옮긴다.
 * 평일 낮 = 월~금 9~18시, 평일 저녁 = 월~금 18~24시, 주말 = 토·일 9~24시.
 */
export function slotsFromProfile(timeSlots: TimeSlot[]): string {
  const chars = EMPTY_SLOTS.split('')
  const fill = (days: number[], from: number, to: number) => {
    for (const day of days) for (let hour = from; hour < to; hour++) chars[slotIndex(day, hour)] = '1'
  }
  const weekdays = [0, 1, 2, 3, 4]
  if (timeSlots.includes('WEEKDAY_DAY')) fill(weekdays, 9, 18)
  if (timeSlots.includes('WEEKDAY_EVENING')) fill(weekdays, 18, 24)
  if (timeSlots.includes('WEEKEND')) fill([5, 6], 9, 24)
  return chars.join('')
}

export type MemberSlots = { userId: number; name: string; slots: string | null }

export type Recommendation = {
  dayOfWeek: number
  startHour: number
  endHour: number
  attendees: MemberSlots[]
  missing: MemberSlots[]
}

/** 추천 모임 시간 길이 */
export const MEETING_HOURS = 2

/**
 * 추천 모임 시간: 2시간 연속으로 되는 사람이 많은 순, 같으면 이른 요일·시각 순.
 * 같은 요일에서 겹치는 시간은 하나만 고르고, 2명 이상 되는 시간만 최대 limit개.
 */
export function recommendMeetingTimes(members: MemberSlots[], limit = 3): Recommendation[] {
  const candidates: Recommendation[] = []
  for (let day = 0; day < DAYS; day++) {
    for (let start = FIRST_HOUR; start + MEETING_HOURS <= FIRST_HOUR + HOURS; start++) {
      const end = start + MEETING_HOURS
      const attendees = members.filter((m) => covers(m.slots, day, start, end))
      if (attendees.length >= 2) {
        candidates.push({ dayOfWeek: day, startHour: start, endHour: end, attendees, missing: members.filter((m) => !attendees.includes(m)) })
      }
    }
  }
  candidates.sort((a, b) => b.attendees.length - a.attendees.length || a.dayOfWeek - b.dayOfWeek || a.startHour - b.startHour)

  const picked: Recommendation[] = []
  for (const candidate of candidates) {
    const overlaps = picked.some(
      (p) => p.dayOfWeek === candidate.dayOfWeek && candidate.startHour < p.endHour && p.startHour < candidate.endHour,
    )
    if (!overlaps) picked.push(candidate)
    if (picked.length === limit) break
  }
  return picked
}

/** 화면에 보이는 짧은 이름: 세 글자 한글 이름이면 성을 뺀다 (김민준 → 민준) */
export function shortName(name: string) {
  return /^[가-힣]{3}$/.test(name) ? name.slice(1) : name.slice(0, 3)
}
