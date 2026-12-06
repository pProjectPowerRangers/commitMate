import { Text } from '@mantine/core'
import { PagePlaceholder } from '../components/PagePlaceholder'

/**
 * 로그인 — 이메일, 비밀번호
 * 로그인 성공 시: setAccessToken(응답의 accessToken) 후
 * useLocation().state?.from?.pathname (없으면 '/')로 이동하면 원래 보던 화면으로 돌아간다.
 */
export default function LoginPage() {
  return (
    <PagePlaceholder title="로그인" owner="현서">
      <Text size="sm">로그인이 필요한 화면에서 넘어오면 로그인 후 그 화면으로 돌아가요.</Text>
    </PagePlaceholder>
  )
}
