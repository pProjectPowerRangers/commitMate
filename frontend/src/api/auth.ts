// 재발급·로그아웃 API. 경로와 응답 모양은 A(현서)의 인증 구현과 맞춰서 이 파일만 고치면 된다.
// 현재 가정: POST /api/auth/refresh → { accessToken }, POST /api/auth/logout
// Refresh Token은 httpOnly 쿠키라 프론트는 읽지 않고, withCredentials로 브라우저가 보내게 한다.
import axios from 'axios'
import {
  applyRefreshedToken,
  clearSession,
  expireSessionIfCurrent,
  getSessionGeneration,
} from '../auth/session'
import { queryClient } from '../lib/queryClient'

// 401 → 재발급 → 401 … 무한 반복을 막기 위해 재발급은 인터셉터가 없는 별도 인스턴스로 부른다
const authClient = axios.create({
  baseURL: '/api',
  withCredentials: true,
  headers: { 'X-Requested-With': 'XMLHttpRequest' },
})

type InflightRefresh = {
  generation: number
  controller: AbortController
  promise: Promise<string | null>
}

let inflight: InflightRefresh | null = null

/**
 * Access Token을 재발급한다. 성공하면 새 토큰, 실패하면 null.
 * - 같은 세션에서 동시에 여러 번 불려도 서버 호출은 한 번만 한다
 * - 응답이 오기 전에 로그아웃·새 로그인으로 세션이 바뀌면 결과를 버리고 null (session.ts의 generation 참고)
 */
export function refreshAccessToken(): Promise<string | null> {
  const generation = getSessionGeneration()
  if (inflight && inflight.generation === generation) return inflight.promise

  const controller = new AbortController()
  const promise = authClient
    .post('/auth/refresh', null, { signal: controller.signal })
    .then((response) => {
      const token: unknown = response.data?.accessToken
      // Security 기본 설정은 로그인 HTML로 리다이렉트할 수 있어서, 토큰이 실제로 왔는지 확인한다
      if (typeof token !== 'string' || token === '') throw new Error('accessToken 없음')
      return applyRefreshedToken(generation, token) ? token : null
    })
    .catch(() => {
      // 로그인 중이던 사람의 세션이 끊겼으면 그 사람의 데이터가 화면에 남지 않게 캐시를 비운다
      if (expireSessionIfCurrent(generation)) queryClient.clear()
      return null
    })
    .finally(() => {
      if (inflight?.promise === promise) inflight = null
    })

  inflight = { generation, controller, promise }
  return promise
}

/** 앱 시작 시 한 번: 새로고침으로 사라진 Access Token을 Refresh 쿠키로 복원한다. */
export async function restoreSession(): Promise<void> {
  await refreshAccessToken()
}

/**
 * 로그아웃. 진행 중인 재발급을 취소하고 로컬 세션·캐시를 먼저 지운 뒤 서버에 알린다.
 * 로컬을 먼저 지워야 로그아웃 도중 도착한 재발급 응답이 다시 로그인시키지 않는다.
 * 서버 호출이 실패해도 로컬은 이미 지워진 상태다.
 */
export async function logout(): Promise<void> {
  inflight?.controller.abort()
  inflight = null
  clearSession()
  queryClient.clear()
  try {
    await authClient.post('/auth/logout')
  } catch {
    // 서버 로그아웃 실패와 관계없이 로컬 상태는 이미 지웠다
  }
}
