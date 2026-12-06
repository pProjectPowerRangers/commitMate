import { Badge, Group, Stack, Text, Title } from '@mantine/core'
import type { ReactNode } from 'react'

type Props = {
  title: string
  owner: string
  children?: ReactNode
}

/** 아직 구현 전인 화면의 자리표시. 담당자가 이 컴포넌트를 지우고 화면을 채우면 된다. */
export function PagePlaceholder({ title, owner, children }: Props) {
  return (
    <Stack gap="sm">
      <Group gap="xs">
        <Title order={2}>{title}</Title>
        <Badge variant="light">담당: {owner}</Badge>
      </Group>
      <Text c="dimmed">아직 구현 전인 화면이에요.</Text>
      {children}
    </Stack>
  )
}
