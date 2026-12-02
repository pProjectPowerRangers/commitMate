import { notifications } from '@mantine/notifications'
import { MutationCache, QueryCache, QueryClient } from '@tanstack/react-query'
import { ApiError } from '../api/errors'

/**
 * 재시도·토스트 공통 정책
 * - 조회: 네트워크 오류·5xx만 최대 1회 재시도. 401·403·404 등 4xx는 재시도하지 않음
 * - 변경(등록·지원·승인 등): 자동 재시도 없음
 * - 실패하면 전역 토스트로 message 표시. 단, 401(재발급·로그인 이동으로 처리)은 제외
 * - 화면이 에러를 직접 보여주면 useQuery/useMutation에 meta: { handlesError: true }를 줘서 토스트 중복을 막는다
 */
type AppMeta = { handlesError?: boolean }

declare module '@tanstack/react-query' {
  interface Register {
    defaultError: ApiError
    queryMeta: AppMeta
    mutationMeta: AppMeta
  }
}

function isRetryable(error: unknown): boolean {
  return error instanceof ApiError && (error.status === 0 || error.status >= 500)
}

function notifyError(error: unknown, meta: AppMeta | undefined) {
  if (meta?.handlesError) return
  if (!(error instanceof ApiError)) return // 취소 등
  if (error.status === 401) return
  notifications.show({ color: 'red', title: '요청 실패', message: error.message })
}

export const queryClient = new QueryClient({
  queryCache: new QueryCache({
    onError: (error, query) => notifyError(error, query.meta),
  }),
  mutationCache: new MutationCache({
    onError: (error, _variables, _onMutateResult, mutation) => notifyError(error, mutation.meta),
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
