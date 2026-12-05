import { Button, Center, Stack, Text } from '@mantine/core'
import { useState } from 'react'
import { retryRestoreSession } from '../api/auth'

/** 앱 시작 때 서버에 닿지 못해 로그인 여부를 모를 때(unavailable) 보호된 화면 대신 보여준다. */
export function ServerUnavailable() {
  const [retrying, setRetrying] = useState(false)

  const retry = async () => {
    setRetrying(true)
    try {
      await retryRestoreSession()
    } finally {
      setRetrying(false)
    }
  }

  return (
    <Center h={240}>
      <Stack align="center" gap="xs">
        <Text fw={600}>서버에 연결할 수 없어요</Text>
        <Text size="sm" c="dimmed">
          로그인 상태를 확인하지 못했어요. 잠시 후 다시 시도해 주세요.
        </Text>
        <Button mt="xs" loading={retrying} onClick={() => void retry()}>
          다시 시도
        </Button>
      </Stack>
    </Center>
  )
}
