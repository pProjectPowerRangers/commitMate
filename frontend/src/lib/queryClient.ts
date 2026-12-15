import { notifications } from '@mantine/notifications'
import { MutationCache, QueryCache, QueryClient } from '@tanstack/react-query'
import { ApiError } from '../api/errors'
import { getSession, getSessionGeneration, onSessionConfirmed } from '../auth/session'

/**
 * 재시도·토스트 공통 정책
 * - 조회: 네트워크 오류·5xx만 최대 1회 재시도. 401·403·404 등 4xx는 재시도하지 않음
 * - 변경(등록·지원·승인 등): 자동 재시도 없음
 * - 실패하면 아래 순서로 처음 맞는 것 하나만 적용한다
 *   1. 이전 세션에서 보낸 요청(로그아웃·다른 계정 로그인 전): 아무것도 안 함. 지금 화면과 상관없는 에러라서
 *   2. meta: { handlesError: true }: 아무것도 안 함 (화면이 직접 보여줌. 예: 로그인 화면의 "비밀번호가 틀렸어요")
 *   3. 로그인 실패(401 AUTH_002): 일반 에러 토스트 (서버 message)
 *   4. 변경의 401 + 비로그인(anonymous): "로그인이 필요해요" + /login으로 이동, 로그인 후 원래 화면으로
 *   5. 변경의 401 + unavailable: "다시 연결 후 다시 시도" 안내만. 이동 없음 (로그인 여부를 모르므로)
 *   6. 401 + 로그인 상태(authenticated): 재발급·재요청 뒤에도 401이라는 뜻. "다시 로그인" 안내만 (조회·변경 모두)
 *   7. 그 밖의 401: 아무것도 안 함 (조회의 401은 공개 화면이 비로그인용으로 보여주고, 보호 화면은 RequireAuth가 /login으로 보냄)
 *   8. 그 밖의 에러: 일반 에러 토스트 (서버 message)
 * - 토스트는 종류별 id를 붙여서, 같은 토스트가 떠 있는 동안 동시에 실패한 같은 에러는 하나만 보인다
 *   (Mantine은 같은 id가 화면·대기열에 있으면 새로 추가하지 않음. 닫힌 뒤 다시 실패하면 다시 뜬다)
 * - checking 중의 변경 요청은 api/client.ts가 복원이 끝날 때까지 붙잡고 있어서, 여기 도착할 때는 이미 checking이 아니다
 * - 세션 확인 결과가 새로 확정되면(로그인, 세션 복원 성공, 연결 재시도 후 비로그인 확인) 진행 중인 조회를 취소하고
 *   캐시를 무효화해서 그 기준으로 다시 불러온다. 정확한 발생 조건은 auth/session.ts의 onSessionConfirmed
 */
type AppMeta = { handlesError?: boolean }

declare module '@tanstack/react-query' {
  interface Register {
    defaultError: ApiError
    queryMeta: AppMeta
    mutationMeta: AppMeta
  }
}

let loginRequiredHandler: (() => void) | null = null

/** 비로그인 사용자의 변경 요청이 401을 받았을 때 화면 이동 (main.tsx에서 /login 이동을 등록). 토스트는 여기 정책이 띄운다. */
export function setLoginRequiredHandler(handler: () => void) {
  loginRequiredHandler = handler
}

function isRetryable(error: unknown): boolean {
  return error instanceof ApiError && (error.status === 0 || error.status >= 500)
}

/**
 * 로그아웃·다른 계정 로그인 전에 보낸 요청의 에러인지 (api/client.ts가 붙인 세션 세대로 판단).
 * meta: { handlesError: true }로 에러를 직접 보여주는 화면도 이걸로 걸러서 이전 세션의 에러를 무시할 수 있다
 */
export function isFromPreviousSession(error: unknown): boolean {
  return (
    error instanceof ApiError &&
    error.sessionGeneration !== undefined &&
    error.sessionGeneration !== getSessionGeneration()
  )
}

/** 위에서부터 처음 맞는 조건 하나만 적용한다 (README "에러 처리" 표와 같은 순서). */
function handleError(error: unknown, meta: AppMeta | undefined, kind: 'query' | 'mutation') {
  if (!(error instanceof ApiError)) return // 취소 등
  if (isFromPreviousSession(error)) return
  if (meta?.handlesError) return

  // 로그인 실패는 "로그인이 필요해요"가 아니라 일반 에러. 로그인 폼이 handlesError를 빠뜨려도 엉뚱한 안내가 뜨지 않게
  if (error.status === 401 && error.code !== 'AUTH_002') {
    const { status } = getSession()
    if (kind === 'mutation' && status === 'anonymous') {
      notifications.show({
        id: 'login-required',
        color: 'blue',
        title: '로그인이 필요해요',
        message: '로그인하면 보던 화면으로 돌아와요.',
      })
      loginRequiredHandler?.()
    } else if (kind === 'mutation' && status === 'unavailable') {
      // 로그인 여부를 모르는 상태라 /login으로 보내지 않는다 (RequireAuth와 같은 기준). 화면·입력은 그대로 둔다
      notifications.show({
        id: 'session-unavailable',
        color: 'yellow',
        title: '로그인 상태를 확인하지 못했어요',
        message: "상단의 '다시 연결' 후 다시 시도해 주세요.",
      })
    } else if (status === 'authenticated') {
      // 같은 세션에서 로그인 상태가 유지됐다 = 재발급(또는 다른 요청이 재발급한 새 토큰)으로 다시 보냈는데도 401.
      // 재발급이 인증 실패였다면 anonymous가 됐을 것이다. 세션은 건드리지 않고 안내만 한다
      notifications.show({
        id: 'auth-rejected',
        color: 'yellow',
        title: '로그인 정보를 확인하지 못했어요',
        message: '로그아웃한 뒤 다시 로그인해 주세요.',
      })
    }
    return
  }

  notifications.show({
    id: `api-error:${error.code}:${error.message}`,
    color: 'red',
    title: '요청 실패',
    message: error.message,
  })
}

export const queryClient = new QueryClient({
  queryCache: new QueryCache({
    onError: (error, query) => handleError(error, query.meta, 'query'),
  }),
  mutationCache: new MutationCache({
    onError: (error, _variables, _onMutateResult, mutation) => handleError(error, mutation.meta, 'mutation'),
  }),
  defaultOptions: {
    queries: {
      retry: (failureCount, error) => failureCount < 1 && isRetryable(error),
    },
    mutations: {
      retry: false,
    },
  },
})

// 세션 확인 결과가 새로 확정되는 순간(session.ts onSessionConfirmed) 화면 데이터를 그 기준으로 다시 불러온다.
// - 로그인·복원 성공: 복원 중이나 비로그인일 때 토큰 없이 받은 응답(예: 프로젝트 상세의 "내 매칭 미리보기")을 로그인 기준으로
// - 연결 재시도 후 비로그인 확인: 서버에 닿지 못해 실패한 공개 조회(예: 프로젝트 목록)를 사용자가 누른 재연결에 이어서 다시 시도.
//   다시 실패하면 그 조회의 실패 상태가 그대로 남는다
// 먼저 진행 중인 조회를 취소한다: invalidateQueries는 데이터가 이미 있는 조회만 취소하고 다시 부르고,
// 아직 데이터가 없는 첫 조회는 진행 중인 (토큰 없는) 요청을 그대로 기다려서 그 응답이 남기 때문이다.
// invalidateQueries는 화면에 떠 있는(active) 조회만 바로 다시 부르고, 나머지는 오래된 것으로 표시만 한다.
onSessionConfirmed(() => {
  void (async () => {
    await queryClient.cancelQueries()
    await queryClient.invalidateQueries()
  })()
})
