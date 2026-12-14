// 모든 API 함수가 쓰는 공통 클라이언트.
// - 성공 응답은 감싸지 않은 데이터 그대로, 실패는 ApiError({ status, code, message })로 바뀐다
// - Access Token이 있으면 Authorization 헤더, 개발 모드 임시 사용자가 있으면 X-User-Id 헤더
// - 401이면 재발급 후 원래 요청을 한 번만 다시 보낸다. 재발급이 인증 실패면 비로그인 상태가 되고 401로 끝낸다
//   (화면 이동은 여기서 하지 않음: 보호된 화면은 RequireAuth, 비로그인의 변경 요청은 lib/queryClient.ts가 /login으로 보냄)
//   · 인증 API(/auth/...)의 401과 로그인 실패(AUTH_002)는 재발급·재요청하지 않는다
//   · 토큰 없이 보낸 요청의 401은 재발급하지 않는다 (비로그인 사용자의 "지원하기" 등).
//     단 세션 복원이 진행 중이면(앱 시작 checking, unavailable에서 다시 시도) 복원 결과를 기다렸다가 로그인됐으면 다시 보낸다
//   · 보낸 토큰이 이미 새 토큰으로 바뀌었으면(다른 요청이 먼저 재발급) 재발급 없이 새 토큰으로 재요청
//   · 요청을 보낸 뒤 로그아웃·새 로그인으로 세션이 바뀌었으면 재발급·재요청 없이 401로 끝낸다
//   · 재발급이 서버에 닿지 못하거나 5xx면 그 에러(NETWORK_ERROR 등)로 끝낸다. 로그인 상태는 유지
// - 실패한 요청의 ApiError에는 요청을 보낼 때의 세션 세대(sessionGeneration)를 붙인다.
//   로그아웃·다른 계정 로그인 전에 보낸 요청의 에러는 lib/queryClient.ts가 토스트·이동 없이 무시한다
import axios, { type InternalAxiosRequestConfig } from 'axios'
import { getSession, getSessionGeneration, isRestorePending } from '../auth/session'
import { getDevUserId } from '../dev/devUser'
import { refreshAccessToken } from './auth'
import { toApiError } from './errors'

export const api = axios.create({
  baseURL: '/api',
  withCredentials: true,
  // Spring Security가 401 대신 로그인 페이지로 리다이렉트하지 않게 한다
  headers: { 'X-Requested-With': 'XMLHttpRequest' },
})

type TrackedConfig = InternalAxiosRequestConfig & {
  /** 이 요청에 실어 보낸 Access Token (없으면 null) */
  _sentToken?: string | null
  /** 이 요청을 보낼 때의 세션 세대 */
  _sentGeneration?: number
  /** 401 뒤 재요청을 이미 한 번 했는지 */
  _retriedAfter401?: boolean
}

/** 인증 API(/auth/...) 요청이거나 서버가 로그인 실패(AUTH_002)라고 답한 401 */
function isCredentialFailure(config: TrackedConfig, data: unknown): boolean {
  if (config.url?.startsWith('/auth/')) return true
  return typeof data === 'object' && data !== null && (data as { code?: unknown }).code === 'AUTH_002'
}

api.interceptors.request.use((config: TrackedConfig) => {
  const { accessToken } = getSession()
  if (accessToken) config.headers.set('Authorization', `Bearer ${accessToken}`)
  config._sentToken = accessToken
  config._sentGeneration = getSessionGeneration()

  const devUserId = getDevUserId()
  if (devUserId) config.headers.set('X-User-Id', devUserId)

  return config
})

api.interceptors.response.use(
  (response) => response,
  async (error: unknown) => {
    // 화면 이동·사용자 전환으로 취소된 요청은 에러로 바꾸지 않는다 (토스트도 띄우지 않음)
    if (axios.isCancel(error)) throw error

    // 요청을 보낼 때의 세션 세대. 재요청 때 config의 값이 다시 쓰이므로 먼저 읽어 둔다
    const sentGeneration = axios.isAxiosError(error)
      ? (error.config as TrackedConfig | undefined)?._sentGeneration
      : undefined
    try {
      return await retryAfter401(error)
    } catch (failure) {
      if (axios.isCancel(failure)) throw failure
      // 어느 세션에서 보낸 요청의 실패인지 붙인다 → lib/queryClient.ts가 이전 세션의 에러를 무시한다
      throw toApiError(failure).withSessionGeneration(sentGeneration)
    }
  },
)

/** 401이면 위 규칙대로 재발급·재요청한다. 재요청하지 않으면 ApiError로 reject */
async function retryAfter401(error: unknown) {
  if (axios.isAxiosError(error) && error.response?.status === 401 && error.config) {
    const config = error.config as TrackedConfig
    const sentGeneration = config._sentGeneration

    // 재요청은 한 번만, 그리고 요청을 보낸 세션이 아직 그대로일 때만 (로그아웃·다른 계정 로그인 후에는 하지 않음)
    if (!config._retriedAfter401 && sentGeneration === getSessionGeneration()) {
      config._retriedAfter401 = true

      // 로그인 실패(AUTH_002)처럼 인증 API 자체가 준 401은 업무상 결과다. 복원을 기다리거나 다시 보내지 않는다
      if (isCredentialFailure(config, error.response?.data)) throw toApiError(error)

      // 같은 만료 토큰으로 보낸 다른 요청이 먼저 재발급을 끝냈으면(또는 복원 중에 보낸 요청인데 복원이 끝났으면),
      // 재발급 없이 새 토큰으로 재요청
      const { accessToken } = getSession()
      if (accessToken && accessToken !== config._sentToken) return api(config)

      // 토큰 없이 보낸 요청은 "로그인이 필요함"이라 재발급할 대상이 아니다.
      // 단 세션 복원이 진행 중이면(앱 시작 checking, unavailable에서 다시 시도) 아래에서 그 결과를 기다린다
      if (!config._sentToken && !isRestorePending()) throw toApiError(error)

      // 재발급이 서버에 닿지 못하면 ApiError(NETWORK_ERROR 등)로 reject되어 그대로 호출한 쪽에 전달된다
      const token = await refreshAccessToken()
      // 새 토큰은 요청 인터셉터가 다시 붙인다
      if (token && sentGeneration === getSessionGeneration()) return api(config)
    }
  }

  throw toApiError(error)
}
