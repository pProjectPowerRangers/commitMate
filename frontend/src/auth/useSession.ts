import { useSyncExternalStore } from 'react'
import { getDevUserId, subscribeDevUser } from '../dev/devUser'
import { getSession, subscribeSession } from './session'

/** 현재 로그인 상태 ({ status, accessToken }) */
export function useSession() {
  return useSyncExternalStore(subscribeSession, getSession)
}

/** 개발 모드 임시 사용자 ID (빌드 결과물에서는 항상 null) */
export function useDevUserId() {
  return useSyncExternalStore(subscribeDevUser, getDevUserId)
}
