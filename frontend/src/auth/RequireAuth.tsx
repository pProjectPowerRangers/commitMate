import { Navigate, Outlet, useLocation } from 'react-router'
import { PageLoader } from '../components/PageLoader'
import { ServerUnavailable } from '../components/ServerUnavailable'
import { useDevUserId, useSession } from './useSession'

/**
 * 로그인이 필요한 화면을 감싼다.
 * - 세션 복원 중(checking)이면 판단을 미루고 로딩만 보여준다 → 새로고침해도 로그인 화면으로 튕기지 않음
 * - 서버에 닿지 못해 로그인 여부를 모르면(unavailable) /login으로 보내지 않고 "다시 시도"를 보여준다
 * - 비로그인이 확정되면 /login으로 보내고, 로그인 후 돌아올 곳을 state.from에 담는다
 * - 개발 모드 임시 사용자가 있으면 통과 (인증 완성 전 개발용)
 */
export function RequireAuth() {
  const { status } = useSession()
  const devUserId = useDevUserId()
  const location = useLocation()

  if (devUserId) return <Outlet />
  if (status === 'checking') return <PageLoader />
  if (status === 'unavailable') return <ServerUnavailable />
  if (status === 'anonymous') return <Navigate to="/login" replace state={{ from: location }} />
  return <Outlet />
}
