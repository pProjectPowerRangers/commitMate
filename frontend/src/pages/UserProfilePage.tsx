import { Text } from '@mantine/core'
import { useParams } from 'react-router'
import { PagePlaceholder } from '../components/PagePlaceholder'

/** 프로필 보기 — 기술·레벨, 관심 분야, 참여 이력, 협업 온도 */
export default function UserProfilePage() {
  const { userId } = useParams()
  return (
    <PagePlaceholder title="프로필 보기" owner="현서">
      <Text size="sm">사용자 ID: {userId}</Text>
    </PagePlaceholder>
  )
}
