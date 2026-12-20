// 서버 enum → 화면에 보이는 한글 라벨. 순서는 서버 enum 선언 순서와 같다.
import type { ProjectField, ProjectStatus, SkillCategory, TimeSlot } from '../api/projects'
import type { CollabGoal, MeetingStyle } from '../api/profile'

/** 백엔드 ProjectField.displayName과 같은 문구 */
export const FIELD_LABELS: Record<ProjectField, string> = {
  WEB: '웹 서비스',
  MOBILE: '모바일 앱',
  AI: 'AI·머신러닝',
  DATA: '데이터 분석·시각화',
  GAME: '게임',
  INFRA: '클라우드·인프라',
  IOT: 'IoT·임베디드',
}

export const FIELD_OPTIONS = (Object.keys(FIELD_LABELS) as ProjectField[]).map((value) => ({
  value,
  label: FIELD_LABELS[value],
}))

/** 역할 = 기술 카테고리 */
export const ROLE_LABELS: Record<SkillCategory, string> = {
  BACKEND: '백엔드',
  FRONTEND: '프론트엔드',
  DEVOPS: 'DevOps',
  AI_DATA: 'AI·데이터',
  UI_UX: 'UI/UX',
  PLANNING: '기획',
}

export const STATUS_LABELS: Record<ProjectStatus, string> = {
  RECRUITING: '모집 중',
  CLOSED: '모집 마감',
  IN_PROGRESS: '진행 중',
  COMPLETED: '완료',
}

export const STATUS_COLORS: Record<ProjectStatus, string> = {
  RECRUITING: 'teal',
  CLOSED: 'gray',
  IN_PROGRESS: 'blue',
  COMPLETED: 'dark',
}

export const TIME_SLOT_LABELS: Record<TimeSlot, string> = {
  WEEKDAY_DAY: '평일 낮',
  WEEKDAY_EVENING: '평일 저녁',
  WEEKEND: '주말',
}

// 협업 방식 글자 (12/19 사용자 테스트 반영). 프로필 편집·프로필·지원자 상세에서 같이 쓴다
export const COLLAB_GOAL_LABELS: Record<CollabGoal, string> = {
  COMPLETE: '학점·완주',
  PORTFOLIO: '포트폴리오·고도화',
  AWARD: '공모전·수상',
}

export const MEETING_STYLE_LABELS: Record<MeetingStyle, string> = {
  OFFLINE: '대면',
  ONLINE: '비대면',
  HYBRID: '대면·비대면 둘 다',
}
