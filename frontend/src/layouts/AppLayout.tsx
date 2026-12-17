import { Anchor, AppShell, Button, Container, Group, Loader, Tooltip } from '@mantine/core'
import { Link, NavLink, Outlet } from 'react-router'
import { logout, retryRestoreSession } from '../api/auth'
import { useSession } from '../auth/useSession'
import { BrandLogo } from '../components/BrandLogo'
import { NotificationBell } from '../components/NotificationBell'
import { DevUserSwitcher } from '../dev/DevUserSwitcher'

function NavButton({ to, label }: { to: string; label: string }) {
  return (
    <NavLink to={to} end={to === '/'}>
      {({ isActive }) => (
        <Button component="span" variant={isActive ? 'light' : 'subtle'} size="sm">
          {label}
        </Button>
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
  const { status } = useSession()

  return (
    <AppShell header={{ height: 60 }} padding="lg">
      <AppShell.Header>
        <Container size="lg" h="100%">
          <Group h="100%" justify="space-between" wrap="nowrap">
            <Group gap="lg" wrap="nowrap">
              <Anchor component={Link} to="/" underline="never" aria-label="CommitMate 홈">
                <BrandLogo />
              </Anchor>
              <Group gap={4} wrap="nowrap">
                <NavButton to="/" label="프로젝트 찾기" />
                <NavButton to="/projects/new" label="프로젝트 등록" />
                <NavButton to="/workspaces" label="협업 공간" />
                <NavButton to="/mypage" label="마이페이지" />
              </Group>
            </Group>

            <Group gap="sm" wrap="nowrap">
              {import.meta.env.DEV && <DevUserSwitcher />}
              {/* 알림(D-9): 로그인했을 때만. 비로그인이면 받을 알림이 없고, 30초 갱신도 401만 낸다 */}
              {status === 'authenticated' && <NotificationBell />}
              {/* 비로그인(서버 연결 실패 포함)이면 서비스 소개(랜딩) 입구를 둔다.
                  확인 중(checking)에는 숨겨서, 로그인한 사용자가 새로고침할 때 잠깐 보였다 사라지지 않게 한다 */}
              {(status === 'anonymous' || status === 'unavailable') && (
                <Button component={Link} to="/welcome" variant="subtle" size="sm">
                  서비스 소개
                </Button>
              )}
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
