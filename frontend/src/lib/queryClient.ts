import { notifications } from '@mantine/notifications'
import { MutationCache, QueryCache, QueryClient } from '@tanstack/react-query'
import { ApiError } from '../api/errors'
import { getSession, onSessionConfirmed } from '../auth/session'

/**
 * 재시도·토스트 공통 정책
 * - 조회: 네트워크 오류·5xx만 최대 1회 재시도. 401·403·404 등 4xx는 재시도하지 않음
 * - 변경(등록·지원·승인 등): 자동 재시도 없음
 * - 실패하면 전역 토스트로 message 표시. 단, 401은 아래처럼 따로 처리
 *   · 조회의 401: 아무것도 안 함 (공개 화면은 비로그인용으로 보여주고, 보호 화면은 RequireAuth가 /login으로 보냄)
 *   · 변경의 401을 비로그인 상태에서 받으면(예: 공개 화면의 "지원하기"): 안내 토스트 + /login으로 이동, 로그인 후 원래 화면으로
 * - 화면이 에러를 직접 보여주면 useQuery/useMutation에 meta: { handlesError: true }를 줘서 토스트·이동을 막는다
 *   (예: 로그인 화면의 "비밀번호가 틀렸어요"는 401이지만 로그인 화면이 직접 보여줌)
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

/** 비로그인 사용자의 변경 요청이 401을 받았을 때 할 일 (main.tsx에서 /login 이동을 등록). */
export function setLoginRequiredHandler(handler: () => void) {
  loginRequiredHandler = handler
}

function isRetryable(error: unknown): boolean {
  return error instanceof ApiError && (error.status === 0 || error.status >= 500)
}

function handleError(error: unknown, meta: AppMeta | undefined, kind: 'query' | 'mutation') {
  if (meta?.handlesError) return
  if (!(error instanceof ApiError)) return // 취소 등

  if (error.status === 401) {
    if (kind === 'mutation' && getSession().status !== 'authenticated') {
      notifications.show({ color: 'blue', title: '로그인이 필요해요', message: '로그인하면 보던 화면으로 돌아와요.' })
      loginRequiredHandler?.()
    }
    return
  }

  notifications.show({ color: 'red', title: '요청 실패', message: error.message })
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
