import { Button, Stack, Text, Title } from '@mantine/core'
import { Link } from 'react-router'

export default function NotFoundPage() {
  return (
    <Stack gap="sm" align="flex-start">
      <Title order={2}>페이지를 찾을 수 없어요</Title>
      <Text c="dimmed">주소가 바뀌었거나 없는 페이지예요.</Text>
      <Button component={Link} to="/" variant="light">
        프로젝트 찾기로 가기
      </Button>
    </Stack>
  )
}
