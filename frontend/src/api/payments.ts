// 결제(공고 상단 노출) API (A-7 백엔드: PaymentController). 모두 로그인 필요, 사용자는 토큰으로 정해진다.
// - POST /api/payments/orders  → 201 주문 만들기. 금액은 서버가 정한다 (PAY_001 팀장 아님, PAY_005 모집 중 아님)
// - POST /api/payments/confirm → 200 결제 승인. 같은 주문이 이미 끝났으면 같은 성공 응답 (멱등)
// - POST /api/payments/fail    → 204 결제창 실패·취소 기록
// - GET  /api/payments/me      → 내 결제 내역 (READY는 빠짐, 최신순)
import { api } from './client'

export type PaymentStatus = 'READY' | 'IN_PROGRESS' | 'DONE' | 'FAILED' | 'CANCELED'

/** 결제창을 열 때 그대로 넘기는 값 */
export type PaymentOrder = {
  orderId: string
  orderName: string
  amount: number
}

/** 결제창이 successUrl 쿼리로 돌려준 값 */
export type PaymentConfirmRequest = {
  paymentKey: string
  orderId: string
  amount: number
}

export type PaymentConfirmResult = {
  orderId: string
  status: PaymentStatus
  amount: number
  projectId: number
  /** "2026-12-22T14:00:00" (서울 시각, 오프셋 없음) */
  boostedUntil: string
}

export type PaymentHistoryItem = {
  orderId: string
  projectId: number
  /** 공고가 삭제됐으면 "삭제된 공고" */
  projectTitle: string
  amount: number
  status: PaymentStatus
  /** DONE일 때만 값이 있다 */
  approvedAt: string | null
  createdAt: string
}

/** 상단 노출 주문을 만든다. 응답 값으로 토스 결제창을 연다 */
export async function createPaymentOrder(projectId: number) {
  const { data } = await api.post<PaymentOrder>('/payments/orders', { projectId })
  return data
}

/** 결제 승인. 금액이 주문과 다르면 400 PAY_003, 다른 승인 요청이 처리 중이면 409 PAY_004 */
export async function confirmPayment(request: PaymentConfirmRequest) {
  const { data } = await api.post<PaymentConfirmResult>('/payments/confirm', request)
  return data
}

/** 결제창에서 실패·취소한 주문을 기록한다. code는 토스가 준 코드 (PAY_PROCESS_CANCELED, USER_CANCEL 등) */
export async function recordPaymentFail(orderId: string, code: string | null) {
  await api.post('/payments/fail', { orderId, code })
}

export async function fetchMyPayments(signal?: AbortSignal) {
  const { data } = await api.get<PaymentHistoryItem[]>('/payments/me', { signal })
  return data
}