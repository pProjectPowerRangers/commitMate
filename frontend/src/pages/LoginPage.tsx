import { Alert, Anchor, Button, Container, Paper, PasswordInput, Stack, Text, TextInput, Title } from '@mantine/core' // 화면 부품 (팀이 쓰는 Mantine)
import { useMutation } from '@tanstack/react-query' // 서버에 "바꿔 줘" 요청을 보낼 때 쓰는 도구
import { useState, type FormEvent } from 'react' // 입력값 저장(useState), 폼 제출 이벤트 타입
import { Link, Navigate, useLocation } from 'react-router' // 링크, 화면 이동, 지금 주소 정보
import { login } from '../api/account' // 1단계에서 만든 로그인 API 함수
import { setAccessToken } from '../auth/session' // 토큰을 메모리에 저장하고 "로그인됨"으로 바꾸는 함수 (우주)
import { useSession } from '../auth/useSession' // 지금 로그인 상태를 읽는 훅 (우주)

/**
 * 로그인 화면 — 이메일, 비밀번호
 * - 성공하면 토큰을 저장하고, 원래 보던 화면(state.from)으로 돌아간다. 없으면 홈('/')
 * - 실패 문구는 토스트 대신 폼 위에 직접 보여준다
 * TODO(PR ④): 프로필 API가 생기면, 프로필이 미완성인 사람은 /profile/edit으로 보낸다
 */
export default function LoginPage() {
    const location = useLocation() // 어디서 넘어왔는지 알기 위해 지금 주소 정보를 읽는다
    const { status } = useSession() // 지금 로그인 상태 (checking / authenticated / anonymous / unavailable)
    const [email, setEmail] = useState('') // 입력한 이메일
    const [password, setPassword] = useState('') // 입력한 비밀번호

    // RequireAuth가 넘겨 준 "원래 보던 화면" 주소. 그냥 /login으로 들어왔으면 없으니까 홈('/')
    const from: string = location.state?.from?.pathname ?? '/'

    const mutation = useMutation({
        mutationFn: login, // 버튼을 누르면 1단계의 login()을 부른다
        meta: { handlesError: true }, // 에러는 이 화면이 직접 보여주니까 공통 토스트는 끈다
        onSuccess: (response) => {
            // 토큰을 저장하면 status가 authenticated로 바뀌고, 아래 <Navigate>가 from으로 이동시킨다
            setAccessToken(response.accessToken)
        },
    })

    // 로그인돼 있으면 (방금 성공했거나, 이미 로그인한 채로 들어옴) 원래 화면으로 보낸다
    if (status === 'authenticated') return <Navigate to={from} replace />

    // 로그인 버튼(또는 Enter)을 눌렀을 때
    const handleSubmit = (event: FormEvent) => {
        event.preventDefault() // 폼의 기본 동작(페이지 새로고침)을 막는다
        mutation.mutate({ email: email.trim(), password }) // 이메일 앞뒤 공백만 지우고 서버로 보낸다
    }

    return (
        <Container size={420} py="xl">
            {/* 제목 */}
            <Title order={2} ta="center">
                로그인
            </Title>

            {/* 가입 화면으로 가는 링크 */}
            <Text c="dimmed" size="sm" ta="center" mt={5}>
                아직 계정이 없나요?{' '}
                <Anchor component={Link} to="/signup" size="sm">
                    회원가입
                </Anchor>
            </Text>

            {/* 입력 카드 */}
            <Paper withBorder shadow="sm" p="lg" mt="lg" radius="md">
                <form onSubmit={handleSubmit} noValidate>
                    <Stack>
                        {/* 실패하면 서버 메시지를 그대로 보여준다. 예: "이메일 또는 비밀번호가 올바르지 않습니다." */}
                        {mutation.isError && (
                            <Alert color="red" variant="light">
                                {mutation.error.message}
                            </Alert>
                        )}

                        <TextInput
                            label="이메일"
                            type="email"
                            placeholder="you@example.com"
                            autoComplete="email" // 브라우저 자동 완성
                            required // 라벨 옆에 빨간 * 표시
                            value={email} // 화면에 보이는 값 = 저장된 값
                            onChange={(event) => setEmail(event.currentTarget.value)} // 입력할 때마다 저장
                        />

                        <PasswordInput
                            label="비밀번호"
                            autoComplete="current-password" // 저장된 비밀번호 자동 완성
                            required
                            value={password}
                            onChange={(event) => setPassword(event.currentTarget.value)}
                        />

                        <Button
                            type="submit" // 누르면 위의 handleSubmit이 실행된다
                            fullWidth
                            loading={mutation.isPending} // 요청 중에는 로딩 표시 + 중복 클릭 막기
                            disabled={email.trim() === '' || password === ''} // 둘 다 입력해야 누를 수 있다
                        >
                            로그인
                        </Button>
                    </Stack>
                </form>
            </Paper>
        </Container>
    )
}