import { Button, Group, MultiSelect, Paper, Stack, Switch, TextInput } from '@mantine/core'
import type { ProjectField, SkillCategory } from '../../api/projects'
import { FIELD_OPTIONS, ROLE_LABELS } from '../../constants/labels'
import { SKILLS } from '../../constants/skills'

// 기술 선택지는 카테고리(역할)별로 묶어서 보여준다
const SKILL_OPTIONS = (Object.keys(ROLE_LABELS) as SkillCategory[]).map((category) => ({
  group: ROLE_LABELS[category],
  items: SKILLS.filter((skill) => skill.category === category).map((skill) => ({
    value: String(skill.id),
    label: skill.name,
  })),
}))

type Props = {
  keyword: string
  onKeywordChange: (value: string) => void
  fields: ProjectField[]
  onFieldsChange: (value: ProjectField[]) => void
  skillIds: number[]
  onSkillIdsChange: (value: number[]) => void
  recruiting: boolean
  onRecruitingChange: (value: boolean) => void
  /** 걸린 조건이 하나라도 있을 때만 "초기화"를 보여준다 */
  canReset: boolean
  onReset: () => void
}

/** 검색창 + 분야·기술 필터 + 모집 중만 보기. 값은 부모(목록 화면)가 URL로 들고 있다. */
export function ProjectFilters(props: Props) {
  return (
    <Paper withBorder radius="md" p="md">
      <Stack gap="sm">
        <TextInput
          placeholder="제목이나 설명으로 검색"
          aria-label="프로젝트 검색"
          value={props.keyword}
          onChange={(event) => props.onKeywordChange(event.currentTarget.value)}
        />
        <Group gap="sm" align="flex-end" wrap="nowrap">
          <MultiSelect
            label="분야"
            placeholder={props.fields.length ? undefined : '전체'}
            data={FIELD_OPTIONS}
            value={props.fields}
            onChange={(value) => props.onFieldsChange(value as ProjectField[])}
            clearable
            flex={1}
          />
          <MultiSelect
            label="기술"
            placeholder={props.skillIds.length ? undefined : '전체'}
            data={SKILL_OPTIONS}
            value={props.skillIds.map(String)}
            onChange={(value) => props.onSkillIdsChange(value.map(Number))}
            searchable
            clearable
            nothingFoundMessage="찾는 기술이 없어요"
            flex={1}
          />
          <Switch
            label="모집 중만"
            checked={props.recruiting}
            onChange={(event) => props.onRecruitingChange(event.currentTarget.checked)}
            mb={8}
            style={{ whiteSpace: 'nowrap' }}
          />
          {props.canReset && (
            <Button variant="subtle" color="gray" onClick={props.onReset}>
              초기화
            </Button>
          )}
        </Group>
      </Stack>
    </Paper>
  )
}
