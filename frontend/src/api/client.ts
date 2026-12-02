// 모든 API 함수가 쓰는 공통 클라이언트.
// - 성공 응답은 감싸지 않은 데이터 그대로, 실패는 ApiError({ status, code, message })로 바뀐다
// - Access Token이 있으면 Authorization 헤더, 개발 모드 임시 사용자가 있으면 X-User-Id 헤더
// - 401이면 재발급을 한 번 시도하고 원래 요청을 다시 보낸다. 재발급도 실패하면 비로그인 상태가 되고,
//   화면 이동은 하지 않는다 (보호된 화면만 RequireAuth가 /login으로 보냄, 공개 화면은 그대로)
import axios, { type InternalAxiosRequestConfig } from 'axios'
import { getSession } from '../auth/session'
import { getDevUserId } from '../dev/devUser'
import { refreshAccessToken } from './auth'
import { toApiError } from './errors'

export const api = axios.create({
  baseURL: '/api',
  withCredentials: true,
  // Spring Security가 401 대신 로그인 페이지로 리다이렉트하지 않게 한다
  headers: { 'X-Requested-With': 'XMLHttpRequest' },
})

api.interceptors.request.use((config) => {
  const { accessToken } = getSession()
  if (accessToken) config.headers.set('Authorization', `Bearer ${accessToken}`)

  const devUserId = getDevUserId()
  if (devUserId) config.headers.set('X-User-Id', devUserId)

  return config
})

type RetriableConfig = InternalAxiosRequestConfig & { _retriedAfterRefresh?: boolean }

api.interceptors.response.use(
  (response) => response,
  async (error: unknown) => {
    // 화면 이동·사용자 전환으로 취소된 요청은 에러로 바꾸지 않는다 (토스트도 띄우지 않음)
    if (axios.isCancel(error)) throw error

    if (axios.isAxiosError(error) && error.response?.status === 401 && error.config) {
      const config = error.config as RetriableConfig
      if (!config._retriedAfterRefresh) {
        config._retriedAfterRefresh = true
        const token = await refreshAccessToken()
        // 새 토큰은 요청 인터셉터가 다시 붙인다
        if (token) return api(config)
      }
    }

    throw toApiError(error)
  },
)
