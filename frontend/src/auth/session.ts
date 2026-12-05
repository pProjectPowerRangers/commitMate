// 로그인 상태를 담는 작은 저장소 (React 밖의 API 클라이언트와 React 화면이 함께 읽는다).
// Access Token은 12/2 합의대로 메모리에만 둔다. 새로고침하면 사라지므로 앱 시작 시 재발급으로 복원한다.
//
// status
// - checking:      앱 시작 직후 재발급으로 세션을 복원하는 중. 보호된 화면은 아직 판단하지 않는다
// - authenticated: Access Token이 있음
// - anonymous:     비로그인 (재발급이 인증 실패로 끝난 경우 포함)
// - unavailable:   앱 시작 때 서버에 닿지 못해 아직 세션을 확인하지 못함. "다시 시도"로 복원을 다시 요청한다
//
// restoreRetrying
// unavailable 상태에서 복원을 다시 요청하는 중인지. 그동안 status는 unavailable 그대로 둔다
// (checking으로 바꾸면 "서버에 연결할 수 없어요" 화면과 버튼이 로딩 화면으로 교체되어 버리므로).
// status가 unavailable이 아니게 되면 항상 false.
//
// generation (세션 세대)
// 로그인·로그아웃처럼 "세션이 바뀌는" 순간마다 1씩 올린다. 재발급은 시작할 때의 세대를 기억했다가,
// 응답이 왔을 때 세대가 바뀌었으면 결과(성공·실패 모두)를 버린다.
// → 로그아웃 뒤 늦게 온 재발급 성공이 다시 로그인시키거나, 새 로그인 뒤 늦게 온 재발급 실패가 로그인을 지우는 일을 막는다.
// 재발급 성공과 복원 재시도는 세션을 바꾸는 일이 아니라서 세대를 올리지 않는다.

export type AuthStatus = 'checking' | 'authenticated' | 'anonymous' | 'unavailable'

export type Session = {
  status: AuthStatus
  accessToken: string | null
  restoreRetrying: boolean
}

let session: Session = { status: 'checking', accessToken: null, restoreRetrying: false }
let generation = 0
const listeners = new Set<() => void>()
const confirmedListeners = new Set<() => void>()

export function getSession(): Session {
  return session
}

export function getSessionGeneration(): number {
  return generation
}

export function subscribeSession(listener: () => void): () => void {
  listeners.add(listener)
  return () => listeners.delete(listener)
}

/** 세션 복원이 진행 중이라 토큰 없이 보낸 요청의 401을 "복원 결과를 기다려 볼" 상황인지 (최초 복원, 명시적 재시도) */
export function isRestorePending(): boolean {
  return session.status === 'checking' || session.restoreRetrying
}

/**
 * 세션 확인 결과가 새로 확정되어, 화면 데이터를 그 기준으로 다시 불러와야 할 때 불린다 (lib/queryClient.ts).
 *
 * 불리는 경우
 * - 로그인 성공 (setAccessToken). 이미 로그인 중이었어도 새 세션이므로 불린다
 * - 세션 복원 성공: 앱 시작 때의 복원, unavailable에서 다시 시도한 복원 모두
 * - unavailable에서 다시 시도한 복원이 비로그인으로 확인됨
 *
 * 불리지 않는 경우
 * - 앱 시작 때의 복원이 바로 비로그인으로 확인됨 (그 전에 받은 응답도 비로그인 기준이라 다시 부를 필요 없음)
 * - 로그인 중 토큰만 교체 (재발급)
 * - 재시도가 네트워크 오류·5xx로 끝남 (unavailable 유지)
 * - 로그아웃·clearSession, 이전 세션에서 시작한 요청의 늦은 응답
 */
export function onSessionConfirmed(listener: () => void): () => void {
  confirmedListeners.add(listener)
  return () => confirmedListeners.delete(listener)
}

function setSession(next: Omit<Session, 'restoreRetrying'> & { restoreRetrying?: boolean }) {
  session = { ...next, restoreRetrying: next.status === 'unavailable' && (next.restoreRetrying ?? false) }
  listeners.forEach((listener) => listener())
}

function notifyConfirmed() {
  confirmedListeners.forEach((listener) => listener())
}

/** 로그인 성공 시 호출 (새 세션 시작). 로그인 화면(A)은 로그인 API 응답의 accessToken으로 이걸 부르면 된다. */
export function setAccessToken(accessToken: string) {
  generation += 1
  setSession({ status: 'authenticated', accessToken })
  notifyConfirmed()
}

/** 서버 호출 없이 이 브라우저의 로그인 상태만 지운다 (세션 종료). 서버 로그아웃까지 하려면 api/auth.ts의 logout()을 쓴다. */
export function clearSession() {
  generation += 1
  setSession({ status: 'anonymous', accessToken: null })
}

/** 재발급 성공 반영. 재발급을 시작한 뒤 세션이 바뀌었으면 버리고 false. */
export function applyRefreshedToken(startedGeneration: number, accessToken: string): boolean {
  if (startedGeneration !== generation) return false
  const wasSignedIn = session.status === 'authenticated'
  setSession({ status: 'authenticated', accessToken })
  if (!wasSignedIn) notifyConfirmed() // 복원 성공. 토큰만 교체한 경우는 제외
  return true
}

/**
 * 재발급이 인증 실패(서버가 4xx로 답함: 401·403, 재발급 API가 없는 404 등)로 끝났을 때. 재발급을 시작한 뒤 세션이 바뀌었으면 아무것도 하지 않는다.
 * 로그인 상태였다가 끊긴 경우 true (그 사람의 캐시를 비우라는 뜻).
 */
export function expireSessionIfCurrent(startedGeneration: number): boolean {
  if (startedGeneration !== generation) return false
  const wasSignedIn = session.status === 'authenticated'
  setSession({ status: 'anonymous', accessToken: null })
  return wasSignedIn
}

/**
 * 재발급이 서버에 닿지 못했거나 5xx로 끝났을 때. 로그인 상태는 건드리지 않는다 (서버 재시작 중에 로그아웃되지 않게).
 * 앱 시작 직후 복원 중이었으면 세션을 확인하지 못했으므로 unavailable로 바꾼다.
 */
export function markUnavailableIfChecking(startedGeneration: number) {
  if (startedGeneration !== generation || session.status !== 'checking') return
  setSession({ status: 'unavailable', accessToken: null })
}

/** unavailable 상태에서 복원 재시도 시작·종료 표시. unavailable이 아니면 켜지 않는다. */
export function setRestoreRetrying(retrying: boolean) {
  if (session.restoreRetrying === retrying) return
  if (retrying && session.status !== 'unavailable') return
  setSession({ ...session, restoreRetrying: retrying })
}

/**
 * unavailable에서 다시 시도한 복원이 비로그인으로 확인됐을 때 (api/auth.ts의 retryRestoreSession).
 * 재시도를 시작한 세션이 그대로이고 실제로 비로그인이 된 경우에만 확인 이벤트를 보낸다.
 * → 그사이 로그아웃(clearSession)·로그인이 있었으면 세대가 바뀌어 무시된다.
 */
export function confirmAnonymousAfterRetry(startedGeneration: number) {
  if (startedGeneration !== generation || session.status !== 'anonymous') return
  notifyConfirmed()
}
