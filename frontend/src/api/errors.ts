import axios from 'axios'

/**
 * 모든 API 실패는 이 형태로 바뀐다. 화면에서는 error.code로 분기하면 된다.
 * - 서버가 { code, message }를 주면 그대로 사용 (팀 공통 에러 형식)
 * - 서버에 닿지 못하면 status 0, code NETWORK_ERROR
 */
export class ApiError extends Error {
  readonly status: number
  readonly code: string

  constructor(status: number, code: string, message: string) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.code = code
  }
}

function isErrorBody(data: unknown): data is { code: string; message: string } {
  return (
    typeof data === 'object' &&
    data !== null &&
    typeof (data as { code?: unknown }).code === 'string' &&
    typeof (data as { message?: unknown }).message === 'string'
  )
}

export function toApiError(error: unknown): ApiError {
  if (error instanceof ApiError) return error
  if (axios.isAxiosError(error)) {
    const response = error.response
    if (!response) {
      return new ApiError(0, 'NETWORK_ERROR', '서버에 연결할 수 없어요. 잠시 후 다시 시도해 주세요.')
    }
    if (isErrorBody(response.data)) {
      return new ApiError(response.status, response.data.code, response.data.message)
    }
    return new ApiError(response.status, `HTTP_${response.status}`, '요청을 처리하지 못했어요.')
  }
  return new ApiError(0, 'UNKNOWN_ERROR', '알 수 없는 오류가 발생했어요.')
}
