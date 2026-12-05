// 인증(A)이 완성되기 전까지 쓰는 개발용 임시 사용자.
// 개발 모드(npm run dev)에서만 동작하고, 빌드 결과물에서는 항상 null이다.
// 주의: 프론트가 X-User-Id 헤더를 붙여도 백엔드가 이 헤더를 해석해야 의미가 있다 (팀 합의 필요).
import { queryClient } from '../lib/queryClient'

const STORAGE_KEY = 'commitmate.devUserId'
const listeners = new Set<() => void>()

export function getDevUserId(): string | null {
  if (!import.meta.env.DEV) return null
  return localStorage.getItem(STORAGE_KEY)
}

export function subscribeDevUser(listener: () => void): () => void {
  listeners.add(listener)
  return () => listeners.delete(listener)
}

export async function setDevUserId(userId: string | null) {
  if (!import.meta.env.DEV) return
  const next = userId?.trim() || null
  if (next === getDevUserId()) return

  // 이전 사용자의 요청과 캐시를 먼저 정리해야 다른 사람의 마이페이지 데이터가 남지 않는다
  await queryClient.cancelQueries()
  queryClient.clear()

  if (next) localStorage.setItem(STORAGE_KEY, next)
  else localStorage.removeItem(STORAGE_KEY)
  listeners.forEach((listener) => listener())
}
