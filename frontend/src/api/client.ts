// 모든 API 함수가 쓰는 공통 클라이언트.
// - 성공 응답은 감싸지 않은 데이터 그대로, 실패는 ApiError({ status, code, message })로 바뀐다
// - Access Token이 있으면 Authorization 헤더, 개발 모드 임시 사용자가 있으면 X-User-Id 헤더
// - 401이면 원래 요청을 한 번만 다시 보낸다. 재발급도 실패하면 비로그인 상태가 되고,
//   화면 이동은 하지 않는다 (보호된 화면만 RequireAuth가 /login으로 보냄, 공개 화면은 그대로)
//   · 보낸 토큰이 이미 새 토큰으로 바뀌었으면(다른 요청이 먼저 재발급) 재발급 없이 새 토큰으로 재요청
//   · 요청을 보낸 뒤 로그아웃·새 로그인으로 세션이 바뀌었으면 재발급·재요청 없이 401로 끝낸다
import axios, { type InternalAxiosRequestConfig } from 'axios'
import { getSession, getSessionGeneration } from '../auth/session'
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

    if (axios.isAxiosError(error) && error.response?.status === 401 && error.config) {
      const config = error.config as TrackedConfig
      const sentGeneration = config._sentGeneration

      // 재요청은 한 번만, 그리고 요청을 보낸 세션이 아직 그대로일 때만 (로그아웃·다른 계정 로그인 후에는 하지 않음)
      if (!config._retriedAfter401 && sentGeneration === getSessionGeneration()) {
        config._retriedAfter401 = true

        // 같은 만료 토큰으로 보낸 다른 요청이 먼저 재발급을 끝냈으면, 재발급 없이 새 토큰으로 재요청
        const { accessToken } = getSession()
        if (accessToken && accessToken !== config._sentToken) return api(config)

        const token = await refreshAccessToken()
        // 새 토큰은 요청 인터셉터가 다시 붙인다
        if (token && sentGeneration === getSessionGeneration()) return api(config)
      }
    }

    throw toApiError(error)
  },
)
