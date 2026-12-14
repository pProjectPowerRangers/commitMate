import { ActionIcon, Anchor, AppShell, Button, Container, Group, Indicator, Loader, Tooltip } from '@mantine/core'
import { Link, NavLink, Outlet } from 'react-router'
import { logout, retryRestoreSession } from '../api/auth'
import { useSession } from '../auth/useSession'
import { DevUserSwitcher } from '../dev/DevUserSwitcher'

function BellIcon() {
  return (
    <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" aria-hidden="true">
      <path d="M6 8a6 6 0 0 1 12 0c0 7 3 9 3 9H3s3-2 3-9" />
      <path d="M10.3 21a1.94 1.94 0 0 0 3.4 0" />
    </svg>
  )
}

function NavButton({ to, label, isNew = false }: { to: string; label: string; isNew?: boolean }) {
  return (
    <NavLink to={to} end={to === '/'}>
      {({ isActive }) => (
        <Indicator label="NEW" size={16} color="red" disabled={!isNew} offset={2} fz={10} fw={700}>
          <Button component="span" variant={isActive ? 'light' : 'subtle'} size="sm">
            {label}
          </Button>
        </Indicator>
      )}
    </NavLink>
  )
}

function AuthArea() {
  const { status, restoreRetrying } = useSession()

  if (status === 'checking') return <Loader size="xs" aria-label="로그인 확인 중" />
  if (status === 'unavailable') {
    // 서버에 닿지 못해 세션을 확인하지 못함. 공개 화면에서도 다시 시도할 수 있게 상단 바에 둔다.
    // 로딩은 보호 화면의 "다시 시도"와 같은 공통 값(restoreRetrying)
    return (
      <Tooltip label="서버에 연결할 수 없어요" withArrow>
        <Button variant="default" size="sm" loading={restoreRetrying} onClick={() => void retryRestoreSession()}>
          다시 연결
        </Button>
      </Tooltip>
    )
  }
  if (status === 'authenticated') {
    return (
      <Button variant="default" size="sm" onClick={() => void logout()}>
        로그아웃
      </Button>
    )
  }
  return (
    <Group gap="xs">
      <Button component={Link} to="/login" variant="default" size="sm">
        로그인
      </Button>
      <Button component={Link} to="/signup" size="sm">
        회원가입
      </Button>
    </Group>
  )
}

/** 모든 화면의 공통 틀: 상단 바 + 본문. PC 전용이라 반응형은 두지 않는다. */
export function AppLayout() {
  return (
    <AppShell header={{ height: 60 }} padding="lg">
      <AppShell.Header>
        <Container size="lg" h="100%">
          <Group h="100%" justify="space-between" wrap="nowrap">
            <Group gap="lg" wrap="nowrap">
              <Anchor component={Link} to="/" fw={700} fz="lg" underline="never">
                CommitMate
              </Anchor>
              <Group gap={4} wrap="nowrap">
                <NavButton to="/" label="프로젝트 찾기" />
                <NavButton to="/projects/new" label="프로젝트 등록" />
                <NavButton to="/workspaces" label="협업 공간" isNew />
                <NavButton to="/mypage" label="마이페이지" />
              </Group>
            </Group>

            <Group gap="sm" wrap="nowrap">
              {import.meta.env.DEV && <DevUserSwitcher />}
              {/* 알림(D-9)에서 읽지 않은 수와 목록을 연결한다 */}
              <Tooltip label="알림 (준비 중)" withArrow>
                <ActionIcon variant="subtle" color="gray" size="lg" aria-label="알림" disabled>
                  <BellIcon />
                </ActionIcon>
              </Tooltip>
              <AuthArea />
            </Group>
          </Group>
        </Container>
      </AppShell.Header>

      <AppShell.Main>
        <Container size="lg">
          <Outlet />
        </Container>
      </AppShell.Main>
    </AppShell>
  )
}
