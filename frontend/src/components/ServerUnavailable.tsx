import { Button, Center, Stack, Text } from '@mantine/core'
import { retryRestoreSession } from '../api/auth'
import { useSession } from '../auth/useSession'

/**
 * 앱 시작 때 서버에 닿지 못해 세션을 확인하지 못했을 때(unavailable) 보호된 화면 대신 보여준다.
 * 다시 시도하는 동안에도 status는 unavailable이라 이 화면이 유지되고, 버튼 로딩은 공통 값(restoreRetrying)을 따른다.
 * (상단 바 "다시 연결"과 같은 값이라 어느 쪽을 눌러도 둘 다 돈다)
 */
export function ServerUnavailable() {
  const { restoreRetrying } = useSession()

  return (
    <Center h={240}>
      <Stack align="center" gap="xs">
        <Text fw={600}>서버에 연결할 수 없어요</Text>
        <Text size="sm" c="dimmed">
          로그인 상태를 확인하지 못했어요. 잠시 후 다시 시도해 주세요.
        </Text>
        <Button mt="xs" loading={restoreRetrying} onClick={() => void retryRestoreSession()}>
          다시 시도
        </Button>
      </Stack>
    </Center>
  )
}
