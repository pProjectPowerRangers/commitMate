// 재발급·로그아웃 API. A(현서)의 인증 구현과 맞춘다 (PR #60에서 확인).
// - POST /api/auth/refresh → { accessToken, userId, name } (여기서는 accessToken만 씀)
// - POST /api/auth/logout → 204
// - Refresh Token은 httpOnly 쿠키(Path=/api/auth, 14일)라 프론트는 읽지 않고, withCredentials로 브라우저가 보내게 한다
import axios from 'axios'
import {
  applyRefreshedToken,
  clearSession,
  confirmAnonymousAfterRetry,
  expireSessionIfCurrent,
  getSession,
  getSessionGeneration,
  markUnavailableIfChecking,
  setRestoreRetrying,
} from '../auth/session'
import { queryClient } from '../lib/queryClient'
import { toApiError } from './errors'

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

class MissingTokenError extends Error {}

// 다른 탭과 동시에 재발급해서 진 경우, 이긴 탭의 응답(Set-Cookie)이 브라우저에 반영될 때까지 기다리는 시간
const LOST_RACE_RETRY_DELAY_MS = 300

/** 재발급 API가 Refresh Token을 거절함 (401 AUTH_004: 만료·무효, 또는 다른 탭이 먼저 교체함) */
function isRefreshTokenRejected(error: unknown): boolean {
  if (!axios.isAxiosError(error) || error.response?.status !== 401) return false
  const data: unknown = error.response.data
  return typeof data === 'object' && data !== null && (data as { code?: unknown }).code === 'AUTH_004'
}

/** ms만큼 기다린다. 그사이 signal이 취소되면(로그아웃) 취소 에러로 reject */
function waitUnlessAborted(ms: number, signal: AbortSignal): Promise<void> {
  return new Promise((resolve, reject) => {
    if (signal.aborted) {
      reject(new axios.CanceledError())
      return
    }
    const onAbort = () => {
      clearTimeout(timer)
      reject(new axios.CanceledError())
    }
    const timer = setTimeout(() => {
      signal.removeEventListener('abort', onAbort)
      resolve()
    }, ms)
    signal.addEventListener('abort', onAbort, { once: true })
  })
}

async function postRefresh(signal: AbortSignal): Promise<string> {
  const response = await authClient.post('/auth/refresh', null, { signal })
  const token: unknown = response.data?.accessToken
  // 리다이렉트된 HTML 등 토큰 없는 2xx 응답을 성공으로 착각하지 않게 확인한다
  if (typeof token !== 'string' || token === '') throw new MissingTokenError('accessToken 없음')
  return token
}

/**
 * 재발급 요청. AUTH_004면 잠깐 기다렸다가 딱 한 번 다시 보낸다 (#80 리뷰에서 A와 합의).
 * 같은 브라우저의 두 탭이 동시에 재발급하면 서버(조건부 UPDATE)는 한쪽만 성공시키고 다른 쪽엔 AUTH_004를 준다.
 * 진 탭의 쿠키는 이미 이긴 탭이 새 값으로 바꿔 놓았으므로, 다시 보내면 새 쿠키로 성공한다.
 * 진짜 만료·무효면 두 번째도 AUTH_004라 그대로 실패한다. 그사이 세션이 바뀌었으면 다시 보내지 않는다.
 */
async function requestRefresh(generation: number, signal: AbortSignal): Promise<string> {
  try {
    return await postRefresh(signal)
  } catch (error) {
    if (!isRefreshTokenRejected(error) || generation !== getSessionGeneration()) throw error
    await waitUnlessAborted(LOST_RACE_RETRY_DELAY_MS, signal)
    if (generation !== getSessionGeneration()) throw error
    return postRefresh(signal)
  }
}

/**
 * 재발급 실패가 "로그인이 끝났다"는 뜻인지.
 * - true: 서버가 4xx로 답함(401·403, 재발급 API가 아직 없는 404 등), 또는 2xx인데 토큰이 없는 응답(로그인 HTML 등).
 *   서버는 정상적으로 답했으므로 비로그인으로 확정한다
 * - false: 서버에 닿지 못함(응답 없음)·5xx·그 밖의 예외 → 세션을 유지한다 (백엔드 재시작 중에 로그아웃되지 않게)
 */
function isAuthFailure(error: unknown): boolean {
  if (error instanceof MissingTokenError) return true
  const status = axios.isAxiosError(error) ? error.response?.status : undefined
  return status !== undefined && status >= 400 && status < 500
}

/**
 * Access Token을 재발급한다.
 * - 성공하면 새 토큰, 서버가 4xx로 답하면 null (로그인 상태였다면 비로그인으로 바뀜)
 *   단 401 AUTH_004는 다른 탭과 동시에 재발급해서 진 경우일 수 있어 한 번 다시 시도한 뒤 판단한다 (requestRefresh)
 * - 서버에 닿지 못하거나 5xx면 ApiError로 reject. 세션은 그대로 둔다 (앱 시작 중이었으면 unavailable)
 * - 같은 세션에서 동시에 여러 번 불려도 서버 호출은 한 번만 한다
 * - 응답이 오기 전에 로그아웃·새 로그인으로 세션이 바뀌면 결과를 버리고 null (session.ts의 generation 참고)
 */
export function refreshAccessToken(): Promise<string | null> {
  const generation = getSessionGeneration()
  if (inflight && inflight.generation === generation) return inflight.promise

  const controller = new AbortController()
  const promise = requestRefresh(generation, controller.signal)
    .then((token) => (applyRefreshedToken(generation, token) ? token : null))
    .catch((error: unknown) => {
      // 로그아웃으로 취소됐거나 그사이 세션이 바뀌었으면 이 결과는 버린다
      if (axios.isCancel(error) || generation !== getSessionGeneration()) return null

      if (isAuthFailure(error)) {
        // 로그인 중이던 사람의 세션이 끊겼으면 그 사람의 데이터가 화면에 남지 않게 캐시를 비운다
        if (expireSessionIfCurrent(generation)) queryClient.clear()
        return null
      }

      markUnavailableIfChecking(generation)
      throw toApiError(error)
    })
    .finally(() => {
      if (inflight?.promise === promise) inflight = null
    })

  inflight = { generation, controller, promise }
  return promise
}

/**
 * 앱 시작 시 한 번: 새로고침으로 사라진 Access Token을 Refresh 쿠키로 복원한다.
 * 서버에 닿지 못하면 상태가 unavailable이 되고, 화면의 "다시 시도"가 retryRestoreSession()을 부른다.
 */
export async function restoreSession(): Promise<void> {
  try {
    await refreshAccessToken()
  } catch {
    // unavailable 상태로 바뀌었고, 화면이 다시 시도 버튼을 보여준다
  }
}

type RetryTask = { id: number; generation: number; promise: Promise<void> }

let retryTask: RetryTask | null = null
let retrySeq = 0

/**
 * unavailable 상태에서 세션 복원을 다시 요청한다 (상단 바 "다시 연결", 보호 화면 "다시 시도").
 * - 진행 중인 동안 session.restoreRetrying이 true. status는 unavailable 그대로 (화면이 교체되지 않게)
 * - 두 버튼을 연달아 눌러도 같은 작업을 공유한다 (재발급 1회)
 * - 결과가 로그인·비로그인이면 확인 이벤트로 화면 데이터를 다시 불러온다 (session.ts onSessionConfirmed)
 * - 네트워크 오류·5xx면 unavailable 유지, 로딩이 꺼져서 다시 누를 수 있다
 * - 재시도 중 로그인·로그아웃이 일어나면 이 재시도의 결과와 로딩 정리는 새 상태를 건드리지 않는다
 *   (결과는 generation으로, 로딩 정리는 작업 id로 구분)
 */
export function retryRestoreSession(): Promise<void> {
  const generation = getSessionGeneration()
  if (retryTask && retryTask.generation === generation) return retryTask.promise
  if (getSession().status !== 'unavailable') return Promise.resolve()

  const id = ++retrySeq
  setRestoreRetrying(true)
  const promise = (async () => {
    try {
      const token = await refreshAccessToken()
      if (token === null) confirmAnonymousAfterRetry(generation)
    } catch {
      // 네트워크 오류·5xx: unavailable 유지
    } finally {
      if (retryTask?.id === id) {
        retryTask = null
        setRestoreRetrying(false)
      }
    }
  })()
  retryTask = { id, generation, promise }
  return promise
}

/**
 * 로그아웃. 진행 중인 재발급을 취소하고 로컬 세션·캐시를 먼저 지운 뒤 서버에 알린다.
 * 로컬을 먼저 지워야 로그아웃 도중 도착한 재발급 응답이 다시 로그인시키지 않는다.
 * 서버 호출이 실패해도 로컬은 이미 지워진 상태다.
 */
export async function logout(): Promise<void> {
  inflight?.controller.abort()
  inflight = null
  retryTask = null // 진행 중이던 복원 재시도의 늦은 정리가 새 상태를 건드리지 않게
  clearSession()
  queryClient.clear()
  try {
    await authClient.post('/auth/logout')
  } catch {
    // 서버 로그아웃 실패와 관계없이 로컬 상태는 이미 지웠다
  }
}
