// 인앱 알림 API (D-9 백엔드: NotificationController). 로그인 필요, 사용자는 토큰으로 정해진다.
// - GET   /api/notifications              → 내 알림 최근 50개 (최근 것 먼저, 읽은 것 포함)
// - GET   /api/notifications/unread-count → { count } 상단 종 배지용
// - PATCH /api/notifications/{id}/read    → 읽음 처리 (204, 이미 읽었어도 204)
// - PATCH /api/notifications/read-all     → 목록 밖의 알림까지 전체 읽음 처리 (204)
import { api } from './client'

export type NotificationType = 'NEW_APPLICATION' | 'APPLICATION_APPROVED' | 'APPLICATION_REJECTED'

export type AppNotification = {
  notificationId: number
  type: NotificationType
  /** 서버가 완성해서 저장한 문장. 화면은 그대로 보여준다 */
  message: string
  /** 눌렀을 때 이동할 프로젝트. 없으면 null */
  projectId: number | null
  read: boolean
  /** ISO-8601, +09:00 */
  createdAt: string
}

export async function fetchNotifications(signal?: AbortSignal) {
  const { data } = await api.get<AppNotification[]>('/notifications', { signal })
  return data
}

export async function fetchUnreadCount(signal?: AbortSignal) {
  const { data } = await api.get<{ count: number }>('/notifications/unread-count', { signal })
  return data.count
}

export async function markNotificationRead(notificationId: number) {
  await api.patch(`/notifications/${notificationId}/read`)
}

export async function markAllNotificationsRead() {
  await api.patch('/notifications/read-all')
}
