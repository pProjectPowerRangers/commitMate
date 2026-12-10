// 회원가입·로그인 API (백엔드 AuthController와 맞춘다)
// - POST /api/auth/signup → 201 { userId, email, name }
// - POST /api/auth/login  → 200 { accessToken, userId, name } + Refresh Token 쿠키
// 재발급·로그아웃은 api/auth.ts(우주)에 있다. 충돌 나지 않게 파일을 나눴다.
import { api } from './client' // 팀 공통 axios. 실패하면 ApiError({ status, code, message })로 바꿔 준다

/** 회원가입 요청 본문 (서버 SignupRequest와 같은 모양) */
export type SignupRequest = {
    email: string // 이메일 (100자 이내)
    password: string // 비밀번호 (8~20자, 영문+숫자)
    name: string // 이름 (30자 이내)
}

/** 회원가입 응답 (비밀번호는 안 온다) */
export type SignupResponse = {
    userId: number // 새로 만든 회원 번호
    email: string // 가입한 이메일
    name: string // 가입한 이름
}

/** 로그인 요청 본문 */
export type LoginRequest = {
    email: string // 이메일
    password: string // 비밀번호
}

/** 로그인 응답 */
export type LoginResponse = {
    accessToken: string // 30분짜리 Access Token. 메모리(session.ts)에만 둔다
    userId: number // 로그인한 회원 번호
    name: string // 로그인한 회원 이름
}

/** 회원가입. 실패하면 ApiError가 던져진다 (이메일 중복이면 409 USER_001) */
export async function signup(request: SignupRequest): Promise<SignupResponse> {
    const response = await api.post<SignupResponse>('/auth/signup', request) // 서버에 가입 요청 (baseURL이 /api라서 앞부분은 생략)
    return response.data // 응답에서 본문만 꺼내서 돌려준다
}

/** 로그인. 실패하면 ApiError가 던져진다 (이메일·비밀번호가 틀리면 401 AUTH_002) */
export async function login(request: LoginRequest): Promise<LoginResponse> {
    const response = await api.post<LoginResponse>('/auth/login', request) // 서버에 로그인 요청. Refresh 쿠키는 브라우저가 알아서 저장한다
    return response.data // 응답에서 본문만 꺼내서 돌려준다
}