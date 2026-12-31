import { Paper, SimpleGrid, Text } from '@mantine/core'
import { LEVEL_EXAMPLES, LEVEL_LABELS, LEVEL_OPTIONS } from '../../constants/levels'

/**
 * 레벨 1~4의 뜻. 레벨 버튼을 누를 때 참고하도록 기술 목록 바로 위에 한 번만 보여 준다.
 * 프로필 편집(내 레벨)과 공고 등록·수정(요구 레벨)이 같은 기준을 보도록 함께 쓴다
 */
export function LevelGuide() {
  return (
    <Paper p="sm" radius="md" bg="gray.0">
      <Text size="xs" fw={600} c="dimmed" mb={6}>
        레벨 기준
      </Text>
      <SimpleGrid cols={2} spacing="md" verticalSpacing={4}>
        {LEVEL_OPTIONS.map((option) => (
          <Text key={option.value} size="xs">
            <Text span fw={700}>
              {option.label}
            </Text>{' '}
            {LEVEL_LABELS[Number(option.value)]}
            {/* 기준 문장 아래에 예시를 한 줄 더 (회색 작은 글씨). 사용자 테스트 반영 */}
            <Text span display="block" size="xs" c="dimmed">
              {LEVEL_EXAMPLES[Number(option.value)]}
            </Text>
          </Text>
        ))}
      </SimpleGrid>
    </Paper>
  )
}
