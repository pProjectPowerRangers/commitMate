// 상세 화면의 기술 한 줄: 팀 최고 레벨 막대(회색)와 지원자 레벨 막대(3색), 요구 레벨 글자.
// 막대 색은 서버가 준 effect 그대로 (계산은 서버 몫)
import { Badge, Group, Progress, Stack, Text } from '@mantine/core'
import { EFFECT_STYLE, MAX_LEVEL } from '../labels'
import type { SkillComparison } from '../types'

/** 레벨(0~4) → 막대 길이(0~100%) */
const toPercent = (level: number) => (level / MAX_LEVEL) * 100      // 레벨 0~4를 막대 길이 0~100%로 바꿔요. 레벨 2면 50%

export function SkillCompareRow({ skill }: { skill: SkillComparison }) {
  // effect가 null이면(이미 처리된 지원) 색 없이 회색
  const effect = skill.effect ? EFFECT_STYLE[skill.effect] : null   // 서버가 정한 색 이름(FILLS 등)으로 labels.ts 표에서 글자와 색을 꺼냄. 프론트는 색을 계산하지 않음. 처리된 지원은 null → 회색.

  return (
    <Stack gap={4}>
      <Group justify="space-between">
        <Group gap={6}>
          <Text size="sm" fw={500}>
            {skill.name}
          </Text>
          <Badge size="xs" variant="outline" color={skill.importance === 'REQUIRED' ? 'red' : 'gray'}>
            {skill.importance === 'REQUIRED' ? '필수' : '우대'}
          </Badge>
        </Group>
        <Text size="xs" c="dimmed">
          요구 {skill.requiredLevel} · 팀 {skill.teamMaxLevel} · 지원자 {skill.applicantLevel}
          {effect && (
            <Text span size="xs" fw={600} c={effect.color} ml={6}>
              {effect.label}
            </Text>
          )}
        </Text>
      </Group>
        {/* 윗줄은 팀 최고 레벨(회색), 아랫줄은 지원자 레벨(3색) */}
      <Progress value={toPercent(skill.teamMaxLevel)} color="#C9CCD1" size="sm" aria-label={`${skill.name} 팀 레벨`} />
      <Progress
        value={toPercent(skill.applicantLevel)}
        color={effect?.color ?? '#C9CCD1'}
        size="sm"
        aria-label={`${skill.name} 지원자 레벨`}
      />
    </Stack>
  )
}
