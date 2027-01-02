// 팀 모임 날짜 계산. 모임은 startsOn부터 endsOn(없으면 계속)까지 같은 요일에 매주 있다 (서버 TeamMeeting과 같은 규칙).
// 날짜는 서버 형식 문자열("2027-01-07")로 다루고 문자열 비교로 앞뒤를 안다.
import type { Meeting, MemberAvailability, WorkspaceProject } from '../api/workspaces'
import { addDays } from './calendar'
import { DAY_LABELS, covers, formatRange, isOn } from './schedule'

/** 시간 하나 (추천 시간을 누르거나 팀 겹침 표에서 끌어서 고른 것). [startHour, endHour) */
export type TimeRange = { dayOfWeek: number; startHour: number; endHour: number }

export type SeoulNow = { today: string; hour: number }

/** 서버와 같은 서울 기준 지금. 사용자의 컴퓨터 시간대와 상관없이 같다 */
export function seoulNow(): SeoulNow {
  const text = new Date().toLocaleString('sv-SE', { timeZone: 'Asia/Seoul' }) // "2027-01-06 12:00:00"
  return { today: text.slice(0, 10), hour: Number(text.slice(11, 13)) }
}

const dayOfWeekOf = (date: string) => (new Date(`${date}T00:00:00Z`).getUTCDay() + 6) % 7
export const mondayOf = (date: string) => addDays(date, -dayOfWeekOf(date))

/** "1/14(목)" */
export function dateLabel(date: string) {
  return `${Number(date.slice(5, 7))}/${Number(date.slice(8, 10))}(${DAY_LABELS[dayOfWeekOf(date)]})`
}

export function occursOn(meeting: Meeting, date: string) {
  return (
    dayOfWeekOf(date) === meeting.dayOfWeek &&
    meeting.startsOn <= date &&
    (meeting.endsOn === null || date <= meeting.endsOn)
  )
}

/** 아직 안 끝난 모임이 남아 있는 것 (서버가 가까운 순으로 준다) */
export const upcoming = (meetings: Meeting[]) => meetings.filter((m) => m.nextDate !== null)

/** 계속 매주 하는 모임. 개수가 "주 N회" */
export const weeklyOf = (meetings: Meeting[]) => upcoming(meetings).filter((m) => m.endsOn === null)

/** 언제 하는 모임인지: "매주" / "1/14(목)부터 매주" / "1/9(토) 한 번만" / "1/12(화)까지" */
export function repeatLabel(meeting: Meeting, today: string) {
  if (meeting.endsOn === null) return meeting.startsOn > today ? `${dateLabel(meeting.startsOn)}부터 매주` : '매주'
  if (meeting.startsOn === meeting.endsOn) return `${dateLabel(meeting.startsOn)} 한 번만`
  return `${dateLabel(meeting.endsOn)}까지`
}

/** 같은 요일에 시간이 겹치는지 (날짜는 보지 않는다) */
export const overlapsRange = (meeting: Meeting, range: TimeRange) =>
  meeting.dayOfWeek === range.dayOfWeek && meeting.startHour < range.endHour && range.startHour < meeting.endHour

/** 고른 시간이 그 모임 안에만 있는지 → 추가가 아니라 삭제하려는 것으로 본다 */
export const isInside = (meeting: Meeting, range: TimeRange) =>
  meeting.dayOfWeek === range.dayOfWeek && meeting.startHour <= range.startHour && range.endHour <= meeting.endHour

const hasHour = (meeting: Meeting, day: number, hour: number) =>
  meeting.dayOfWeek === day && meeting.startHour <= hour && hour < meeting.endHour

/** 팀 겹침 표에서 from 칸부터 to 칸까지 끌 때 실제로 고를 수 있는 마지막 칸. 정해진 모임 바로 앞에서 멈춘다 */
export function dragLimit(meetings: Meeting[], day: number, from: number, to: number) {
  const taken = (hour: number) => meetings.some((m) => hasHour(m, day, hour))
  if (taken(from)) return from // 정해진 모임에서 시작하면 그 모임 삭제
  const step = Math.sign(to - from)
  let last = from
  while (last !== to && !taken(last + step)) last += step
  return last
}

/** 그날 모임 시간. 이어지는 모임(매주 20~22시 + 한 번만 18~20시)은 한 덩어리로 보여 준다 */
export function meetingBlocks(meetings: Meeting[], date: string) {
  const blocks: { startHour: number; endHour: number }[] = []
  for (const m of meetings.filter((m) => occursOn(m, date)).sort((a, b) => a.startHour - b.startHour)) {
    const last = blocks.at(-1)
    if (last && last.endHour === m.startHour) last.endHour = m.endHour
    else blocks.push({ startHour: m.startHour, endHour: m.endHour })
  }
  return blocks
}

const isFinished = (date: string, endHour: number, now: SeoulNow) =>
  date < now.today || (date === now.today && endHour <= now.hour)

/** 적용 시점 하나. weekly = false면 그날 한 번만 */
export type StartOption = { key: string; firstDate: string; weekly: boolean; label: string; hint: string; disabled: boolean }

/**
 * 고른 시간을 언제부터 적용할지의 선택지와 기본값.
 * 이번 주 모임을 이미 했으면 다음 주부터, 아니면 이번 주부터가 기본이다.
 */
export function startOptions(
  project: WorkspaceProject,
  meetings: Meeting[],
  range: TimeRange,
  now: SeoulNow,
): { options: StartOption[]; defaultKey: string | null; metThisWeek: string | null } {
  const notStarted = now.today < project.startDate
  const monday = mondayOf(notStarted ? project.startDate : now.today)
  const thisDate = addDays(monday, range.dayOfWeek)
  const nextDate = addDays(thisDate, 7)
  const thisWeek = notStarted ? '프로젝트 첫 주' : '이번 주'
  const nextWeek = notStarted ? '그다음 주' : '다음 주'

  const blocked = (date: string) => {
    if (date < now.today || (date === now.today && range.startHour <= now.hour)) return '이미 지난 시간이에요'
    if (date < project.startDate || date > project.endDate) return '프로젝트 기간이 아니에요'
    return null
  }
  // 이미 정한 모임과 겹치면 서버가 409로 막는다 → 고르기 전에 알려 준다
  const conflict = (date: string, weekly: boolean) => {
    const other = upcoming(meetings).find(
      (m) =>
        overlapsRange(m, range) &&
        (m.endsOn === null || date <= m.endsOn) &&
        (weekly || m.startsOn <= date),
    )
    return other ? `${formatRange(other.dayOfWeek, other.startHour, other.endHour)} 모임과 겹쳐요` : null
  }
  const thisBlocked = blocked(thisDate) ?? conflict(thisDate, true)
  const nextBlocked = blocked(nextDate) ?? conflict(nextDate, true)

  const options: StartOption[] = [
    { key: 'this', firstDate: thisDate, weekly: true, label: `${thisWeek}부터 매주`, hint: thisBlocked ?? `첫 모임 ${dateLabel(thisDate)}`, disabled: !!thisBlocked },
    { key: 'next', firstDate: nextDate, weekly: true, label: `${nextWeek}부터 매주`, hint: nextBlocked ?? `첫 모임 ${dateLabel(nextDate)}`, disabled: !!nextBlocked },
  ]

  const onceDate = [thisDate, nextDate].find((date) => !blocked(date) && !conflict(date, false))
  if (onceDate) {
    const week = onceDate === thisDate ? thisWeek : nextWeek
    options.push({
      key: 'once',
      firstDate: onceDate,
      weekly: false,
      label: `${week} 한 번만`,
      hint: dateLabel(onceDate),
      disabled: false,
    })
  }

  const metThisWeek =
    meetings
      .map((m) => ({ m, date: addDays(mondayOf(now.today), m.dayOfWeek) }))
      .filter(({ m, date }) => date >= project.startDate && occursOn(m, date) && isFinished(date, m.endHour, now))
      .map(({ date }) => date)
      .sort()
      .at(-1) ?? null
  const preferred = metThisWeek ? ['next', 'this', 'once'] : ['this', 'next', 'once']
  const defaultKey = preferred.find((key) => options.some((o) => o.key === key && !o.disabled)) ?? null
  return { options, defaultKey, metThisWeek }
}

/** 고른 시간에 되는 사람 / 안 되는 사람 / 아직 가능 시간을 안 적은 사람 */
export function splitMembers(members: MemberAvailability[], { dayOfWeek, startHour, endHour }: TimeRange) {
  const hours = Array.from({ length: endHour - startHour }, (_, i) => startHour + i)
  return {
    available: members.filter((m) => covers(m.slots, dayOfWeek, startHour, endHour)),
    unavailable: members
      .filter((m) => m.slots !== null && !covers(m.slots, dayOfWeek, startHour, endHour))
      .map((m) => ({ ...m, partial: hours.filter((hour) => isOn(m.slots, dayOfWeek, hour)) })),
    unknown: members.filter((m) => m.slots === null),
  }
}
