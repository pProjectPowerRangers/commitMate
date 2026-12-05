import { Button, Group, TextInput, Tooltip } from '@mantine/core'
import { useState } from 'react'
import { useDevUserId } from '../auth/useSession'
import { setDevUserId } from './devUser'

/** 개발 모드에서만 상단 바에 나오는 임시 사용자 전환. 바꾸면 진행 중인 요청과 캐시를 비운다. */
export function DevUserSwitcher() {
  const devUserId = useDevUserId()
  const [draft, setDraft] = useState(devUserId ?? '')

  return (
    <Tooltip label="개발용: 인증 전까지 X-User-Id 헤더로 보낼 사용자 ID" withArrow>
      <Group gap={4} wrap="nowrap">
        <TextInput
          size="xs"
          w={110}
          placeholder="dev 사용자 ID"
          value={draft}
          onChange={(event) => setDraft(event.currentTarget.value)}
          onKeyDown={(event) => {
            if (event.key === 'Enter') void setDevUserId(draft)
          }}
          aria-label="개발용 사용자 ID"
        />
        <Button size="xs" variant="default" onClick={() => void setDevUserId(draft)}>
          적용
        </Button>
        {devUserId && (
          <Button
            size="xs"
            variant="subtle"
            color="gray"
            onClick={() => {
              setDraft('')
              void setDevUserId(null)
            }}
          >
            해제
          </Button>
        )}
      </Group>
    </Tooltip>
  )
}
