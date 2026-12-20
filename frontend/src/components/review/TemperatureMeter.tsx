// 협업 온도 표시 (B-8): 숫자 + 색 막대 (상세 설계 4장 "온도(숫자 + 색 막대)").
// 처음 36.5℃에서 평가에 따라 오르내리고 0~99℃ 사이. 색은 낮을수록 차갑게, 높을수록 따뜻하게.
import { Badge, Group, Progress, Stack, Text, Tooltip } from '@mantine/core'
import { MAX_TEMPERATURE, formatTemperature, temperatureColor } from '../../lib/temperature'

/**
 * 큰 숫자 + 막대. 프로필 화면용.
 * compact: 숫자와 막대를 한 줄에 두고 "기록이 적어요"는 아래 줄로 (마이페이지 요약 카드, D-15)
 */
export function TemperatureMeter({ value, fewReviews, compact = false }: { value: number; fewReviews: boolean; compact?: boolean }) {
  const color = temperatureColor(value)
  if (compact) {
    return (
      <Stack gap={4}>
        <Group gap="xs" wrap="nowrap">
          <Text fw={700} size="lg" c={color} lh={1} style={{ flexShrink: 0 }}>
            {formatTemperature(value)}
          </Text>
          <Progress value={(value / MAX_TEMPERATURE) * 100} color={color} size="sm" radius="xl" style={{ flex: 1 }} aria-label="협업 온도" />
        </Group>
        {fewReviews && (
          <Text size="xs" c="dimmed">
            아직 협업 기록이 적어요
          </Text>
        )}
      </Stack>
    )
  }
  return (
    <Stack gap={6}>
      <Group gap="xs" align="baseline">
        <Text fw={700} fz={28} c={color} lh={1}>
          {formatTemperature(value)}
        </Text>
        {fewReviews && (
          <Text size="sm" c="dimmed">
            아직 협업 기록이 적어요
          </Text>
        )}
      </Group>
      <Progress value={(value / MAX_TEMPERATURE) * 100} color={color} size="md" radius="xl" maw={360} aria-label="협업 온도" />
    </Stack>
  )
}

/** 작은 배지. 지원자 카드용 (점수 옆에 두지 않고 이름 옆에 둬서 매칭 점수와 섞이지 않게) */
// reviewCount를 주면 "(평가 N건)"을 붙인다. 평가 0건이면 36.5℃가 좋은 평가가 아니라 기본값이라는 걸 알 수 있게 (사용자 테스트 반영)
export function TemperatureBadge({ value, reviewCount }: { value: number; reviewCount?: number | null }) {
  return (
    <Tooltip label="함께한 팀원들의 평가로 오르내리는 협업 온도 (처음 36.5℃, 매칭 점수엔 안 들어가요)" withArrow multiline w={240}>
      <Badge variant="light" color={temperatureColor(value)} tt="none">
        협업 {formatTemperature(value)}
        {reviewCount != null && ` (평가 ${reviewCount}건)`}
      </Badge>
    </Tooltip>
  )
}
