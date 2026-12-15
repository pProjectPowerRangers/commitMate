import { ActionIcon, Badge, Button, Center, Divider, Group, Indicator, Loader, Popover, ScrollArea, Stack, Text, UnstyledButton } from '@mantine/core'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { useNavigate } from 'react-router'
import {
  fetchNotifications,
  fetchUnreadCount,
  markAllNotificationsRead,
  markNotificationRead,
  type AppNotification,
  type NotificationType,
} from '../api/notifications'
import { applicantKeys } from '../features/applicants/queries'

/**
 * 읽지 않은 수 갱신 주기 (기획: 30초). 서버 푸시가 없어서(WebSocket 범위 밖) 주기적으로 다시 부른다.
 * 창이 백그라운드면 멈추고, 창으로 돌아오면 바로 다시 부른다 (TanStack Query 기본 동작).
 */
const NOTIFICATION_REFRESH_MS = 30_000

const TYPE_BADGE: Record<NotificationType, { label: string; color: string }> = {
  NEW_APPLICATION: { label: '새 지원', color: 'blue' },
  APPLICATION_APPROVED: { label: '승인', color: 'teal' },
  APPLICATION_REJECTED: { label: '결과', color: 'gray' },
}

/** 새 지원은 팀장이 받으니 관리 화면(지원자 탭)으로, 승인·거절은 지원자가 받으니 프로젝트 상세로 */
function linkOf(notification: AppNotification): string | null {
  if (notification.projectId == null) return null
  return notification.type === 'NEW_APPLICATION'
    ? `/projects/${notification.projectId}/manage?tab=applicants` // 밸런스 탭을 보고 있었어도 지원자 탭으로
    : `/projects/${notification.projectId}`
}

/** "방금", "5분 전", "3시간 전", "2일 전", 일주일이 넘으면 "12.04" */
function timeAgo(isoDateTime: string, now: Date = new Date()): string {
  const minutes = Math.floor((now.getTime() - new Date(isoDateTime).getTime()) / 60_000)
  if (minutes < 1) return '방금'
  if (minutes < 60) return `${minutes}분 전`
  const hours = Math.floor(minutes / 60)
  if (hours < 24) return `${hours}시간 전`
  const days = Math.floor(hours / 24)
  if (days < 7) return `${days}일 전`
  return isoDateTime.slice(5, 10).replace('-', '.')
}

/**
 * 서버 문장의 **굵게** 부분만 굵은 글씨로 보여 준다. 그 밖의 표시는 해석하지 않는다(글자 그대로 출력, HTML 아님).
 * "**A**에 **B** 역할" → ["", "A", "에 ", "B", " 역할"]: 홀수 번째 조각이 굵게
 */
function renderMessage(message: string) {
  return message.split('**').map((part, index) =>
    index % 2 === 1 ? <strong key={index}>{part}</strong> : part,
  )
}

function NotificationItem({ notification, onOpen }: { notification: AppNotification; onOpen: () => void }) {
  const badge = TYPE_BADGE[notification.type]
  return (
    <UnstyledButton
      onClick={onOpen}
      px="sm"
      py={8}
      style={{
        borderRadius: 'var(--mantine-radius-sm)',
        background: notification.read ? undefined : 'var(--mantine-color-blue-light)',
      }}
    >
      <Stack gap={4}>
        <Badge size="xs" variant="light" color={badge.color}>
          {badge.label}
        </Badge>
        {/* pre-line: 정원 마감 거절처럼 두 줄짜리 문장의 줄바꿈을 살린다 */}
        <Text size="sm" fw={notification.read ? 400 : 500} lh={1.4} style={{ whiteSpace: 'pre-line' }}>
          {renderMessage(notification.message)}
        </Text>
        <Text size="xs" c="dimmed">
          {timeAgo(notification.createdAt)}
        </Text>
      </Stack>
    </UnstyledButton>
  )
}

/** 상단 바 알림 종 (D-9). 로그인한 사용자에게만 보인다 */
export function NotificationBell() {
  const [opened, setOpened] = useState(false)
  const navigate = useNavigate()
  const queryClient = useQueryClient()

  const unread = useQuery({
    queryKey: ['notifications', 'unread-count'],
    queryFn: ({ signal }) => fetchUnreadCount(signal),
    refetchInterval: NOTIFICATION_REFRESH_MS,
    // 배경 갱신이라 실패해도 30초마다 에러 토스트를 띄우지 않는다. 배지만 이전 값으로 둔다
    meta: { handlesError: true },
  })

  // 목록은 종을 열었을 때부터 닫을 때까지만 갱신한다
  const list = useQuery({
    queryKey: ['notifications', 'list'],
    queryFn: ({ signal }) => fetchNotifications(signal),
    enabled: opened,
    refetchInterval: NOTIFICATION_REFRESH_MS,
    meta: { handlesError: true },
  })

  const refreshNotifications = () => queryClient.invalidateQueries({ queryKey: ['notifications'] })

  const markAllRead = useMutation({
    mutationFn: markAllNotificationsRead,
    onSettled: refreshNotifications,
  })

  const markRead = useMutation({
    mutationFn: markNotificationRead,
    // 실패해도 이동은 막지 않는다. 다음 갱신 때 다시 읽지 않음으로 보일 뿐이라 토스트는 띄우지 않는다
    meta: { handlesError: true },
    onSettled: refreshNotifications,
  })

  function open(notification: AppNotification) {
    if (!notification.read) markRead.mutate(notification.notificationId)
    setOpened(false)
    // 이미 같은 프로젝트의 지원자 탭을 보고 있으면 이동만으로는 다시 조회하지 않는다.
    if (notification.type === 'NEW_APPLICATION' && notification.projectId != null) {
      void queryClient.invalidateQueries({ queryKey: applicantKeys.all(notification.projectId) })
    }
    const link = linkOf(notification)
    if (link) void navigate(link)
  }

  const count = unread.data ?? 0

  return (
    <Popover opened={opened} onChange={setOpened} position="bottom-end" width={340} shadow="md" withArrow>
      <Popover.Target>
        <Indicator label={count > 99 ? '99+' : count} size={16} disabled={count === 0} color="red" offset={4}>
          <ActionIcon
            variant="subtle"
            color="gray"
            size="lg"
            aria-label={count > 0 ? `알림, 읽지 않은 알림 ${count}개` : '알림'}
            onClick={() => setOpened((o) => !o)}
          >
            <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" aria-hidden="true">
              <path d="M6 8a6 6 0 0 1 12 0c0 7 3 9 3 9H3s3-2 3-9" />
              <path d="M10.3 21a1.94 1.94 0 0 0 3.4 0" />
            </svg>
          </ActionIcon>
        </Indicator>
      </Popover.Target>

      <Popover.Dropdown p="xs">
        <Group justify="space-between" pl="sm">
          <Text fw={600} size="sm">알림</Text>
          <Button
            variant="subtle"
            size="xs"
            disabled={unread.data === 0 && !list.data?.some((item) => !item.read)}
            loading={markAllRead.isPending}
            onClick={() => markAllRead.mutate()}
          >
            전체 읽음
          </Button>
        </Group>
        <Divider my={4} />
        {list.isPending ? (
          <Center py="lg">
            <Loader size="sm" />
          </Center>
        ) : list.isError ? (
          <Text size="sm" c="dimmed" ta="center" py="lg">
            알림을 불러오지 못했어요
          </Text>
        ) : list.data.length === 0 ? (
          <Text size="sm" c="dimmed" ta="center" py="lg">
            아직 받은 알림이 없어요
          </Text>
        ) : (
          <ScrollArea.Autosize mah={420}>
            <Stack gap={2}>
              {list.data.map((notification) => (
                <NotificationItem
                  key={notification.notificationId}
                  notification={notification}
                  onOpen={() => open(notification)}
                />
              ))}
            </Stack>
          </ScrollArea.Autosize>
        )}
      </Popover.Dropdown>
    </Popover>
  )
}
