import { Alert, Anchor, Button, Container, Paper, PasswordInput, Stack, Text, TextInput, Title } from '@mantine/core' // 화면 부품
import { useMutation } from '@tanstack/react-query' // 서버에 "바꿔 줘" 요청을 보낼 때 쓰는 도구
import { useState, type FormEvent } from 'react' // 입력값 저장, 폼 제출 이벤트 타입
import { Link, Navigate } from 'react-router' // 링크, 화면 이동
import { login, signup } from '../api/account' // 1단계에서 만든 API 함수 두 개
import { ApiError } from '../api/errors' // 팀 공통 에러 모양 ({ status, code, message })
import { setAccessToken } from '../auth/session' // 토큰 저장 + "로그인됨"으로 바꾸기 (우주)
import { useSession } from '../auth/useSession' // 지금 로그인 상태 읽기 (우주)

/** 입력 칸 값 */
type FormState = {
  email: string // 이메일
  password: string // 비밀번호
  passwordConfirm: string // 비밀번호 확인 (화면에서만 비교하고 서버로는 안 보낸다)
  name: string // 이름
}

/** 칸별 에러 문구. 문제가 없는 칸은 아예 없다 (Partial = 전부 선택 항목) */
type FormErrors = Partial<Record<keyof FormState, string>>

const INITIAL_FORM: FormState = { email: '', password: '', passwordConfirm: '', name: '' } // 처음엔 모두 빈 칸

// 서버 SignupRequest와 같은 규칙. 서버가 최종 확인하지만, 보내기 전에 미리 알려 주려고 화면에도 둔다
const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/ // "글자@글자.글자" 모양인지
const PASSWORD_PATTERN = /^(?=.*[A-Za-z])(?=.*\d).+$/ // 영문 1개 이상 + 숫자 1개 이상 (서버 정규식과 똑같다)

/** 입력값을 검사해서 칸별 에러 문구를 돌려준다. 문제가 없으면 빈 객체 {} */
function validate(form: FormState): FormErrors {
  const errors: FormErrors = {} // 에러를 모을 그릇
  const email = form.email.trim() // 앞뒤 공백은 빼고 검사
  const name = form.name.trim() // 앞뒤 공백은 빼고 검사

  // 이메일: 비었는지 → 모양 → 길이 순서로 하나만 알려 준다
  if (email === '') errors.email = '이메일을 입력해 주세요'
  else if (!EMAIL_PATTERN.test(email)) errors.email = '이메일 형식이 올바르지 않습니다'
  else if (email.length > 100) errors.email = '이메일은 100자 이내로 입력해 주세요'

  // 비밀번호: 비었는지 → 길이 → 영문+숫자
  if (form.password === '') errors.password = '비밀번호를 입력해 주세요'
  else if (form.password.length < 8 || form.password.length > 20) errors.password = '비밀번호는 8~20자로 입력해 주세요'
  else if (!PASSWORD_PATTERN.test(form.password)) errors.password = '비밀번호는 영문과 숫자를 모두 포함해야 합니다'

  // 비밀번호 확인: 위에서 입력한 비밀번호와 같은지
  if (form.passwordConfirm !== form.password) errors.passwordConfirm = '비밀번호가 일치하지 않습니다'

  // 이름: 비었는지 → 길이
  if (name === '') errors.name = '이름을 입력해 주세요'
  else if (name.length > 30) errors.name = '이름은 30자 이내로 입력해 주세요'

  return errors // 모은 에러를 돌려준다
}

/**
 * 회원가입 화면 — 이메일, 비밀번호(+확인), 이름
 * - 가입에 성공하면 같은 이메일·비밀번호로 바로 로그인하고 /profile/edit으로 보낸다 (가입 API는 토큰을 안 줘서)
 * - 이메일 중복(409 USER_001)은 이메일 칸 아래에, 그 밖의 실패는 폼 위에 보여준다
 * - 이미 로그인한 사람이 들어오면 홈으로 보낸다
 */
export default function SignupPage() {
  const { status } = useSession() // 지금 로그인 상태
  const [form, setForm] = useState<FormState>(INITIAL_FORM) // 입력값 4개
  const [submitted, setSubmitted] = useState(false) // 가입 버튼을 한 번이라도 눌렀는지 (그 뒤부터 에러를 보여준다)
  const [done, setDone] = useState(false) // 가입 + 자동 로그인까지 끝났는지 (끝나면 프로필 편집으로)

  const errors = submitted ? validate(form) : {} // 지금 화면에 보여줄 칸별 에러

  // 칸 하나의 값만 바꾸는 함수 (나머지 칸은 그대로 둔다)
  const set = (key: keyof FormState, value: string) => setForm((prev) => ({ ...prev, [key]: value }))

  const mutation = useMutation({
    mutationFn: async () => {
      const email = form.email.trim() // 앞뒤 공백 제거
      await signup({ email, password: form.password, name: form.name.trim() }) // 1) 가입. 실패하면 여기서 바로 에러로 끝난다
      try {
        return await login({ email, password: form.password }) // 2) 방금 만든 계정으로 로그인해서 토큰을 받는다
      } catch {
        // 가입은 됐는데 로그인만 실패한 드문 경우. 다시 가입하면 이메일 중복이 나니까 로그인 화면으로 안내한다
        throw new ApiError(0, 'SIGNUP_LOGIN_FAILED', '가입은 완료됐어요. 로그인 화면에서 다시 로그인해 주세요.')
      }
    },
    meta: { handlesError: true }, // 에러는 이 화면이 직접 보여주니까 공통 토스트는 끈다
    onSuccess: (response) => {
      setDone(true) // 먼저 "끝났음"을 표시해야 아래에서 홈이 아니라 프로필 편집으로 간다
      setAccessToken(response.accessToken) // 로그인 상태로 바꾼다
    },
  })

  // 가입을 막 마쳤으면 프로필 편집으로 (status보다 먼저 확인해야 홈으로 새지 않는다)
  if (done) return <Navigate to="/profile/edit" replace />
  // 이미 로그인한 사람은 가입할 필요가 없으니 홈으로
  if (status === 'authenticated') return <Navigate to="/" replace />

  // 서버가 "이메일 중복"이라고 하면 그 문구를 이메일 칸에 붙인다. 아니면 undefined (붙일 것 없음)
  const duplicateEmail = mutation.error?.code === 'USER_001' ? mutation.error.message : undefined
  // 가입은 됐는데 로그인만 실패했는지 (그때는 로그인 화면 링크를 같이 보여준다)
  const signedUpButLoginFailed = mutation.error?.code === 'SIGNUP_LOGIN_FAILED'

  // 가입하기 버튼(또는 Enter)을 눌렀을 때
  const handleSubmit = (event: FormEvent) => {
    event.preventDefault() // 폼의 기본 동작(페이지 새로고침)을 막는다
    setSubmitted(true) // 이제부터 에러를 보여준다
    if (Object.keys(validate(form)).length > 0) return // 입력에 문제가 하나라도 있으면 서버로 보내지 않는다
    mutation.mutate() // 문제가 없으면 가입 → 자동 로그인 시작
  }

  return (
      <Container size={420} py="xl">
        {/* 제목 */}
        <Title order={2} ta="center">
          회원가입
        </Title>

        {/* 로그인 화면으로 가는 링크 */}
        <Text c="dimmed" size="sm" ta="center" mt={5}>
          이미 계정이 있나요?{' '}
          <Anchor component={Link} to="/login" size="sm">
            로그인
          </Anchor>
        </Text>

        {/* 입력 카드 */}
        <Paper withBorder shadow="sm" p="lg" mt="lg" radius="md">
          <form onSubmit={handleSubmit} noValidate>
            <Stack>
              {/* 이메일 중복이 아닌 실패(서버 연결 실패 등)는 폼 위에 보여준다 */}
              {mutation.isError && !duplicateEmail && (
                  <Alert color="red" variant="light">
                    {mutation.error.message}
                    {/* 가입은 됐는데 로그인만 실패했으면 로그인 화면 링크를 붙인다 */}
                    {signedUpButLoginFailed && (
                        <>
                          {' '}
                          <Anchor component={Link} to="/login" size="sm">
                            로그인하러 가기
                          </Anchor>
                        </>
                    )}
                  </Alert>
              )}

              <TextInput
                  label="이메일"
                  type="email"
                  placeholder="you@example.com"
                  autoComplete="email" // 브라우저 자동 완성
                  required // 라벨 옆에 빨간 * 표시
                  value={form.email}
                  onChange={(event) => {
                    set('email', event.currentTarget.value) // 입력값 저장
                    if (duplicateEmail) mutation.reset() // 이메일을 고치면 "이미 가입된 이메일" 문구를 지운다
                  }}
                  error={errors.email ?? duplicateEmail} // 입력 규칙 에러가 먼저, 없으면 서버의 중복 에러
              />

              <PasswordInput
                  label="비밀번호"
                  description="8~20자, 영문과 숫자를 모두 포함" // 라벨 아래 회색 안내
                  autoComplete="new-password" // 브라우저가 "새 비밀번호"로 저장하게
                  required
                  value={form.password}
                  onChange={(event) => set('password', event.currentTarget.value)}
                  error={errors.password}
              />

              <PasswordInput
                  label="비밀번호 확인"
                  autoComplete="new-password"
                  required
                  value={form.passwordConfirm}
                  onChange={(event) => set('passwordConfirm', event.currentTarget.value)}
                  error={errors.passwordConfirm}
              />

              <TextInput
                  label="이름"
                  placeholder="팀원에게 보일 이름"
                  autoComplete="name"
                  required
                  value={form.name}
                  onChange={(event) => set('name', event.currentTarget.value)}
                  error={errors.name}
              />

              <Button type="submit" fullWidth loading={mutation.isPending}>
                {/* 요청 중에는 로딩 표시 + 중복 클릭 막기 */}
                가입하기
              </Button>
            </Stack>
          </form>
        </Paper>
      </Container>
  )
}