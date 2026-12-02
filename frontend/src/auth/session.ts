// 로그인 상태를 담는 작은 저장소 (React 밖의 API 클라이언트와 React 화면이 함께 읽는다).
// Access Token은 12/2 합의대로 메모리에만 둔다. 새로고침하면 사라지므로 앱 시작 시 재발급으로 복원한다.
//
// status
// - checking:      앱 시작 직후 재발급으로 세션을 복원하는 중. 보호된 화면은 아직 판단하지 않는다
// - authenticated: Access Token이 있음
// - anonymous:     비로그인 (재발급 실패 포함)

export type AuthStatus = 'checking' | 'authenticated' | 'anonymous'

export type Session = {
  status: AuthStatus
  accessToken: string | null
}

let session: Session = { status: 'checking', accessToken: null }
const listeners = new Set<() => void>()

export function getSession(): Session {
  return session
}

export function subscribeSession(listener: () => void): () => void {
  listeners.add(listener)
  return () => listeners.delete(listener)
}

function setSession(next: Session) {
  session = next
  listeners.forEach((listener) => listener())
}

/** 로그인·재발급 성공 시 호출. 로그인 화면(A)은 로그인 API 응답의 accessToken으로 이걸 부르면 된다. */
export function setAccessToken(accessToken: string) {
  setSession({ status: 'authenticated', accessToken })
}

/** 서버 호출 없이 이 브라우저의 로그인 상태만 지운다. 서버 로그아웃까지 하려면 api/auth.ts의 logout()을 쓴다. */
export function clearSession() {
  setSession({ status: 'anonymous', accessToken: null })
}
