import { Badge, Group, Tooltip } from '@mantine/core'
import type { SkillDetail, SkillSummary } from '../../api/projects'
import { skillName } from '../../constants/skills'

type Props = {
  skills: (SkillSummary | SkillDetail)[]
  /** 이 개수까지만 보여주고 나머지는 "+N" (목록 카드용) */
  max?: number
  /** 상세 화면: 요구 숙련도(Lv.)도 표시 */
  showLevel?: boolean
}

/** 요구 기술 배지. 필수는 진하게, 우대는 연하게. 서버가 필수부터 정렬해서 준다. */
export function SkillBadges({ skills, max, showLevel = false }: Props) {
  const visible = max === undefined ? skills : skills.slice(0, max)
  const hidden = skills.length - visible.length

  return (
    <Group gap={6}>
      {visible.map((skill) => (
        <Tooltip key={skill.skillId} label={skill.required ? '필수 기술' : '우대 기술'} withArrow>
          <Badge variant={skill.required ? 'filled' : 'light'} radius="sm" tt="none">
            {skillName(skill.skillId)}
            {showLevel && 'requiredLevel' in skill && ` · Lv.${skill.requiredLevel}`}
          </Badge>
        </Tooltip>
      ))}
      {hidden > 0 && (
        <Badge variant="default" radius="sm" tt="none">
          +{hidden}
        </Badge>
      )}
    </Group>
  )
}
