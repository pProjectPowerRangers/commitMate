# CommitMate 프론트엔드

React + TypeScript + Vite · React Router · TanStack Query · Mantine · axios

## 실행

```bash
npm install
npm run dev      # http://localhost:5173, /api 요청은 localhost:8080 백엔드로 프록시
npm run lint
npm run build
```

백엔드는 루트 README대로 띄워 두세요. `/api` 프록시는 **로컬 개발 전용**이고 빌드 결과물에는 들어가지 않아요.

## 폴더

```
src/
  main.tsx              Provider 설정 + 앱 시작 시 세션 복원
  app/router.tsx        경로 목록 (화면 추가는 여기에 한 줄)
  layouts/AppLayout.tsx 상단 바 + 본문
  pages/                화면 하나 = 파일 하나 ← 각자 자기 파일만 채우면 됨
  api/client.ts         공통 axios 클라이언트 (토큰, 401 재발급, 에러 변환)
  api/auth.ts           재발급·로그아웃 API (A 인증 구현과 맞출 곳)
  api/errors.ts         ApiError
  auth/                 로그인 상태(session), RequireAuth, useSession
  lib/queryClient.ts    재시도·토스트 공통 정책
  dev/                  개발 모드 전용 임시 사용자 (X-User-Id)
```

## 화면 (MVP 8화면 = 10경로)

| 경로 | 화면 | 로그인 | 담당 | 파일 |
|---|---|---|---|---|
| `/` | 프로젝트 찾기 (홈) | | 태준 | `ProjectListPage` |
| `/login` | 로그인 | | 현서 | `LoginPage` |
| `/signup` | 회원가입 | | 현서 | `SignupPage` |
| `/profile/edit` | 프로필 편집 | 필요 | 현서 | `ProfileEditPage` |
| `/users/:userId` | 프로필 보기 | | 현서 | `UserProfilePage` |
| `/projects/new` | 프로젝트 등록 | 필요 | 태준 | `ProjectFormPage` |
| `/projects/:projectId/edit` | 프로젝트 수정 | 필요 | 태준 | `ProjectFormPage` |
| `/projects/:projectId` | 프로젝트 상세 | | 태준, 서연 | `ProjectDetailPage` |
| `/projects/:projectId/manage?tab=applicants\|balance` | 프로젝트 관리 (지원자 / 팀 밸런스) | 필요 | 서연(지원자), 우주(팀 밸런스) | `ProjectManagePage` |
| `/mypage` | 마이페이지 | 필요 | 우주, 태준 | `MyPage` |

MVP 화면 밖에 서비스 소개(랜딩) 화면이 하나 더 있어요.

| 경로 | 화면 | 로그인 | 담당 | 파일 |
|---|---|---|---|---|
| `/welcome` | 서비스 소개 (랜딩) | | 우주 | `LandingPage` (`pages/landing/`) |

- 공통 상단 바(`AppLayout`) 없이 전체 화면으로 떠요. 비로그인 상단 바의 "서비스 소개" 버튼으로 들어가요
- 화면의 점수·온도·이름은 모두 예시라 API를 부르지 않아요
- "회원가입 없이 시작하기"는 비로그인도 볼 수 있는 프로젝트 찾기(`/`)로 보내요

## API 함수 쓰는 법

기능별로 `src/api/<기능>.ts`에 함수를 만들고, 화면에서는 TanStack Query로 부르세요.

```ts
// src/api/projects.ts
import { api } from './client'

export type Project = { projectId: number; title: string }

// signal을 넘겨야 화면 이동·사용자 전환 때 진행 중인 요청이 취소돼요
export async function fetchProject(projectId: number, signal?: AbortSignal) {
  const { data } = await api.get<Project>(`/projects/${projectId}`, { signal })
  return data // 성공 응답은 감싸지 않은 데이터 그대로
}

export async function createProject(body: { title: string }) {
  const { data } = await api.post<Project>('/projects', body)
  return data
}
```

```tsx
// 화면
const { data, isPending } = useQuery({
  queryKey: ['projects', projectId],
  queryFn: ({ signal }) => fetchProject(projectId, signal),
})

const create = useMutation({ mutationFn: createProject })
```

- `queryKey`는 `['기능', ...식별자]` 형태로 맞춰 주세요 (예: `['projects', id]`, `['applications', 'mine']`)
- 토큰 헤더, 401 재발급, 에러 변환은 클라이언트가 해요. 화면에서 따로 처리하지 않아도 돼요

## 에러 처리

실패하면 항상 `ApiError { status, code, message }`가 와요 (서버 공통 형식 `{ code, message }` 그대로, 서버에 못 닿으면 `NETWORK_ERROR`).

| 구분 | 공통 정책 |
|---|---|
| 조회 (`useQuery`) | 네트워크 오류·5xx만 1회 재시도. 401·403·404 등 4xx는 재시도 안 함 |
| 변경 (`useMutation`: 등록·지원·승인 등) | 자동 재시도 없음 |
| 세션 확인 결과가 확정될 때 | 로그인, 세션 복원 성공, "다시 연결" 후 비로그인 확인 순간 진행 중인 조회를 취소하고 캐시를 무효화해서 화면에 떠 있는 조회를 다시 불러와요 (서버가 꺼져 실패한 목록도 재연결에 이어서 다시 시도) |

실패했을 때 전역에서 하는 일은 **위에서부터 처음 맞는 줄 하나만** 적용돼요 (`src/lib/queryClient.ts`).

| 순서 | 경우 | 전역 처리 |
|---|---|---|
| 1 | 이전 세션에서 보낸 요청 (요청 중에 로그아웃하거나 다른 계정으로 로그인함) | 아무것도 안 함 (토스트·이동 없음). 지금 화면과 상관없는 에러라서 |
| 2 | `meta: { handlesError: true }` | 아무것도 안 함 (화면이 직접 보여줌) |
| 3 | 로그인 실패 (401 `AUTH_002`) | 일반 에러 토스트 (`message`) |
| 4 | 변경의 401 + 비로그인(`anonymous`) | "로그인이 필요해요" 토스트 + `/login`으로 이동, 로그인하면 보던 화면으로 돌아와요 (예: 공개 화면의 "지원하기") |
| 5 | 변경의 401 + `unavailable` | "로그인 상태를 확인하지 못했어요. 상단의 '다시 연결' 후 다시 시도해 주세요." 이동하지 않아서 화면·입력이 그대로 남아요 |
| 6 | 401 + 로그인 상태(`authenticated`) (조회·변경 모두) | 재발급하고 다시 보냈는데도 401이라는 뜻이에요. "로그인 정보를 확인하지 못했어요. 로그아웃한 뒤 다시 로그인해 주세요." 안내만 하고 세션·화면은 그대로 둬요 |
| 7 | 그 밖의 401 (비로그인·`unavailable`의 조회) | 아무것도 안 함. 공개 화면은 비로그인용으로 보여주고, 보호 화면은 `RequireAuth`가 `/login`으로 보내요 |
| 8 | 그 밖의 에러 | 일반 에러 토스트 (`message`) |

- **같은 토스트는 하나만**: 토스트마다 종류별 id(일반 에러는 `code`+`message`)를 붙여서, 같은 토스트가 떠 있는 동안 동시에 실패한 같은 에러는 하나만 보여요. 닫힌 뒤 다시 실패하면 다시 떠요.
- **이전 세션 판단**: 공통 클라이언트가 `ApiError.sessionGeneration`에 요청을 보낼 때의 세션 세대를 붙여요. 로그인·로그아웃마다 세대가 바뀌어요 (`src/auth/session.ts`). 세션 만료(재발급 실패)는 세대가 그대로라 4번 "로그인이 필요해요"가 떠요.

화면에서 에러를 직접 보여줄 때는 `meta: { handlesError: true }`를 줘서 토스트·로그인 이동이 일어나지 않게 하세요.
이때 이전 세션의 에러까지 걸러 주는 건 화면 몫이라, 필요하면 `isFromPreviousSession(error)`(`src/lib/queryClient.ts`)로 무시하세요.
로그인 화면의 "비밀번호가 틀렸어요"(401 `AUTH_002`)도 이렇게 직접 처리해요. 빠뜨려도 3번 덕분에 "로그인이 필요해요"가 뜨지는 않아요. 인증 API(`/auth/...`)의 401은 재발급·재요청 없이 바로 전달돼요.

로그인이 필요한 모달(예: 지원하기)은 **열기 전에** `useSession().status`를 확인하는 걸 권장해요. 401 뒤 이동은 마지막 안전장치라, 이동하면 모달에 쓰던 내용이 사라져요.
- `anonymous`: 로그인 유도 / `unavailable`: "다시 연결" 안내 / `checking`: 버튼 비활성 (권장안, C-5에서 확정)

```tsx
const apply = useMutation({
  mutationFn: applyToProject,
  meta: { handlesError: true },
  onError: (error) => {
    if (error.code === 'ALREADY_APPLIED') setFormError('이미 지원한 프로젝트예요')
  },
})
```

## 로그인 상태

- Access Token은 **메모리**, Refresh Token은 **httpOnly 쿠키** (12/2 합의)
- 새로고침하면 Access Token이 사라지므로 앱 시작 시 재발급으로 복원해요. 그동안 상태는 `checking`
- `useSession()`의 `status`: `checking` | `authenticated` | `anonymous` | `unavailable`
  - `unavailable`: 앱 시작 때 서버에 닿지 못해 세션을 확인하지 못함. 보호 화면은 "서버에 연결할 수 없어요 + 다시 시도", 상단 바는 "다시 연결" 버튼
  - 다시 시도하는 동안에도 `status`는 `unavailable`이고 `useSession().restoreRetrying`이 `true`예요. 두 버튼은 이 값으로 함께 로딩을 보여줘요
- 로그인이 필요한 화면은 `router.tsx`에서 `RequireAuth` 아래에 두세요. 복원 중이면 로딩, 비로그인이면 `/login`으로 보내요. 공개 화면은 재발급이 실패해도 이동하지 않아요
- 세션은 재발급에 서버가 **4xx로 답했을 때만**(401·403, 재발급 API가 아직 없으면 404) 끝나요. 서버 재시작 중의 네트워크 오류·5xx로는 로그아웃되지 않아요
- 토큰 없이 보낸 요청의 401은 재발급하지 않아요 (비로그인 사용자의 요청, 비밀번호가 틀린 로그인)
- 로그인 성공 시: `setAccessToken(accessToken)` 후 `location.state?.from?.pathname ?? '/'`로 이동
- 로그아웃: `logout()` (서버 호출 + 로컬 상태·캐시 정리)

인증 API는 A(현서) 구현과 맞췄어요: 재발급 `POST /api/auth/refresh` → `{ accessToken, userId, name }`, 로그아웃 `POST /api/auth/logout` → 204, Refresh Token 쿠키 `Path=/api/auth`.

## 개발용 임시 사용자 (X-User-Id)

인증이 완성되기 전까지 `npm run dev`에서만 상단 바에 사용자 ID 입력칸이 나와요.

- 적용하면 모든 요청에 `X-User-Id` 헤더가 붙고, 로그인이 필요한 화면도 들어갈 수 있어요
- 사용자를 바꾸면 진행 중인 조회를 취소하고 Query 캐시를 비워요 (이전 사용자 데이터가 남지 않게)
- **백엔드가 이 헤더를 읽어야 의미가 있어요.** 어디서 해석할지는 팀 합의가 필요해요
- 빌드 결과물에는 입력칸도 헤더도 들어가지 않아요
