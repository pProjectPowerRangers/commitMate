// 재발급·로그아웃 API. 경로와 응답 모양은 A(현서)의 인증 구현과 맞춰서 이 파일만 고치면 된다.
// 현재 가정: POST /api/auth/refresh → { accessToken }, POST /api/auth/logout
// Refresh Token은 httpOnly 쿠키라 프론트는 읽지 않고, withCredentials로 브라우저가 보내게 한다.
import axios from 'axios'
import { clearSession, getSession, setAccessToken } from '../auth/session'
import { queryClient } from '../lib/queryClient'

// 401 → 재발급 → 401 … 무한 반복을 막기 위해 재발급은 인터셉터가 없는 별도 인스턴스로 부른다
const authClient = axios.create({
  baseURL: '/api',
  withCredentials: true,
  headers: { 'X-Requested-With': 'XMLHttpRequest' },
})

let refreshing: Promise<string | null> | null = null

/**
 * Access Token을 재발급한다. 성공하면 새 토큰, 실패하면 null.
 * 동시에 여러 번 불려도 서버 호출은 한 번만 한다 (여러 요청이 한꺼번에 401을 받는 경우).
 */
export function refreshAccessToken(): Promise<string | null> {
  refreshing ??= authClient
    .post('/auth/refresh')
    .then((response) => {
      const token: unknown = response.data?.accessToken
      // Security 기본 설정은 로그인 HTML로 리다이렉트할 수 있어서, 토큰이 실제로 왔는지 확인한다
      if (typeof token !== 'string' || token === '') throw new Error('accessToken 없음')
      setAccessToken(token)
      return token
    })
    .catch(() => {
      const wasSignedIn = getSession().status === 'authenticated'
      clearSession()
      // 로그인 중이던 사람의 세션이 끊겼으면 그 사람의 데이터가 화면에 남지 않게 캐시를 비운다
      if (wasSignedIn) queryClient.clear()
      return null
    })
    .finally(() => {
      refreshing = null
    })
  return refreshing
}

/** 앱 시작 시 한 번: 새로고침으로 사라진 Access Token을 Refresh 쿠키로 복원한다. */
export async function restoreSession(): Promise<void> {
  await refreshAccessToken()
}

/** 서버 로그아웃(쿠키 삭제) 후 이 브라우저의 상태와 캐시를 지운다. 서버 호출이 실패해도 로컬은 지운다. */
export async function logout(): Promise<void> {
  try {
    await authClient.post('/auth/logout')
  } catch {
    // 서버 로그아웃 실패와 관계없이 로컬 상태는 지운다
  } finally {
    clearSession()
    queryClient.clear()
  }
}
