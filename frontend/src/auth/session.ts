// 로그인 상태를 담는 작은 저장소 (React 밖의 API 클라이언트와 React 화면이 함께 읽는다).
// Access Token은 12/2 합의대로 메모리에만 둔다. 새로고침하면 사라지므로 앱 시작 시 재발급으로 복원한다.
//
// status
// - checking:      앱 시작 직후 재발급으로 세션을 복원하는 중. 보호된 화면은 아직 판단하지 않는다
// - authenticated: Access Token이 있음
// - anonymous:     비로그인 (재발급 실패 포함)
//
// generation (세션 세대)
// 로그인·로그아웃처럼 "세션이 바뀌는" 순간마다 1씩 올린다. 재발급은 시작할 때의 세대를 기억했다가,
// 응답이 왔을 때 세대가 바뀌었으면 결과(성공·실패 모두)를 버린다.
// → 로그아웃 뒤 늦게 온 재발급 성공이 다시 로그인시키거나, 새 로그인 뒤 늦게 온 재발급 실패가 로그인을 지우는 일을 막는다.
// 재발급 성공 자체는 같은 세션의 토큰 교체라서 세대를 올리지 않는다.

export type AuthStatus = 'checking' | 'authenticated' | 'anonymous'

export type Session = {
  status: AuthStatus
  accessToken: string | null
}

let session: Session = { status: 'checking', accessToken: null }
let generation = 0
const listeners = new Set<() => void>()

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

function setSession(next: Session) {
  session = next
  listeners.forEach((listener) => listener())
}

/** 로그인 성공 시 호출 (새 세션 시작). 로그인 화면(A)은 로그인 API 응답의 accessToken으로 이걸 부르면 된다. */
export function setAccessToken(accessToken: string) {
  generation += 1
  setSession({ status: 'authenticated', accessToken })
}

/** 서버 호출 없이 이 브라우저의 로그인 상태만 지운다 (세션 종료). 서버 로그아웃까지 하려면 api/auth.ts의 logout()을 쓴다. */
export function clearSession() {
  generation += 1
  setSession({ status: 'anonymous', accessToken: null })
}

/** 재발급 성공 반영. 재발급을 시작한 뒤 세션이 바뀌었으면 버리고 false. */
export function applyRefreshedToken(startedGeneration: number, accessToken: string): boolean {
  if (startedGeneration !== generation) return false
  setSession({ status: 'authenticated', accessToken })
  return true
}

/**
 * 재발급 실패 반영. 재발급을 시작한 뒤 세션이 바뀌었으면 아무것도 하지 않는다.
 * 로그인 상태였다가 끊긴 경우 true (그 사람의 캐시를 비우라는 뜻).
 */
export function expireSessionIfCurrent(startedGeneration: number): boolean {
  if (startedGeneration !== generation) return false
  const wasSignedIn = session.status === 'authenticated'
  setSession({ status: 'anonymous', accessToken: null })
  return wasSignedIn
}
