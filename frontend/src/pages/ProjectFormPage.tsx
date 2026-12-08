import {
  Button,
  Checkbox,
  Chip,
  Group,
  Input,
  NumberInput,
  Paper,
  SegmentedControl,
  Select,
  Stack,
  Text,
  TextInput,
  Textarea,
  Title,
} from '@mantine/core'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useState, type FormEvent, type ReactNode } from 'react'
import { useNavigate, useParams } from 'react-router'
import {
  createProject,
  type ProjectCreateRequest,
  type ProjectField,
  type SkillCategory,
  type TimeSlot,
} from '../api/projects'
import { PagePlaceholder } from '../components/PagePlaceholder'
import { FIELD_OPTIONS, ROLE_LABELS, TIME_SLOT_LABELS } from '../constants/labels'
import { SKILLS, skillName } from '../constants/skills'
import { toDateString } from '../lib/date'

// 서버(ProjectCreateRequest·Project 엔티티)와 같은 제한
const TITLE_MAX = 100
const DESCRIPTION_MAX = 2000
const MAX_FIELDS = 3
const HOURS_MIN = 1
const HOURS_MAX = 40
const CAPACITY_MIN = 1
const CAPACITY_MAX = 10
const DEFAULT_LEVEL = 2
const LEVEL_OPTIONS = ['1', '2', '3', '4'].map((value) => ({ value, label: `Lv.${value}` }))

const ROLE_KEYS = Object.keys(ROLE_LABELS) as SkillCategory[]
const TIME_SLOT_KEYS = Object.keys(TIME_SLOT_LABELS) as TimeSlot[]

type RoleRow = { role: SkillCategory | null; capacity: number | string }
type SkillRow = { skillId: number; required: boolean; requiredLevel: number }

type FormState = {
  title: string
  description: string
  fields: ProjectField[]
  deadline: string
  startDate: string
  endDate: string
  weeklyHours: number | string // NumberInput은 비우면 ''를 준다
  timeSlots: TimeSlot[]
  leaderRole: SkillCategory | null
  roles: RoleRow[]
  skills: SkillRow[]
}

type FormErrors = Partial<Record<keyof FormState, string>>

const INITIAL_FORM: FormState = {
  title: '',
  description: '',
  fields: [],
  deadline: '',
  startDate: '',
  endDate: '',
  weeklyHours: 10,
  timeSlots: [],
  leaderRole: null,
  roles: [{ role: null, capacity: 1 }],
  skills: [],
}

/** 서버가 400으로 막는 규칙을 미리 검사한다. 날짜는 yyyy-MM-dd 문자열이라 문자열 비교로 앞뒤를 안다 */
function validate(form: FormState): FormErrors {
  const errors: FormErrors = {}
  const today = toDateString()

  if (!form.title.trim()) errors.title = '제목을 입력해 주세요.'
  if (!form.description.trim()) errors.description = '소개를 입력해 주세요.'
  if (form.fields.length === 0) errors.fields = '분야를 1개 이상 골라 주세요.'

  if (!form.deadline) errors.deadline = '모집 마감일을 골라 주세요.'
  else if (form.deadline < today) errors.deadline = '모집 마감일은 오늘 이후여야 해요.'
  if (!form.startDate) errors.startDate = '시작일을 골라 주세요.'
  else if (form.deadline && form.startDate < form.deadline) errors.startDate = '시작일은 모집 마감일 이후여야 해요.'
  if (!form.endDate) errors.endDate = '종료일을 골라 주세요.'
  else if (form.startDate && form.endDate < form.startDate) errors.endDate = '종료일은 시작일 이후여야 해요.'

  const hours = Number(form.weeklyHours)
  if (form.weeklyHours === '' || hours < HOURS_MIN || hours > HOURS_MAX) {
    errors.weeklyHours = `주당 ${HOURS_MIN}~${HOURS_MAX}시간으로 입력해 주세요.`
  }
  if (form.timeSlots.length === 0) errors.timeSlots = '활동 시간대를 1개 이상 골라 주세요.'

  if (form.roles.some((row) => row.role === null)) errors.roles = '역할을 골라 주세요.'
  else if (form.roles.some((row) => row.capacity === '' || Number(row.capacity) < CAPACITY_MIN)) {
    errors.roles = `모집 인원은 ${CAPACITY_MIN}명 이상이어야 해요.`
  }
  if (!form.leaderRole) errors.leaderRole = '내가 맡을 역할을 골라 주세요.'

  if (form.skills.length === 0) errors.skills = '요구 기술을 1개 이상 추가해 주세요.'
  else if (!form.skills.some((skill) => skill.required)) errors.skills = '필수 기술을 1개 이상 지정해 주세요.'

  return errors
}

/** 검사를 통과한 폼 → 서버 요청 */
function toRequest(form: FormState): ProjectCreateRequest {
  return {
    title: form.title.trim(),
    description: form.description.trim(),
    fields: form.fields,
    deadline: form.deadline,
    startDate: form.startDate,
    endDate: form.endDate,
    weeklyHours: Number(form.weeklyHours),
    timeSlots: form.timeSlots,
    leaderRole: form.leaderRole as SkillCategory,
    roles: form.roles.map((row) => ({ role: row.role as SkillCategory, capacity: Number(row.capacity) })),
    skills: form.skills,
  }
}

function Section({ title, description, children }: { title: string; description?: string; children: ReactNode }) {
  return (
    <Paper withBorder radius="md" p="lg">
      <Stack gap="md">
        <div>
          <Title order={4}>{title}</Title>
          {description && (
            <Text size="sm" c="dimmed">
              {description}
            </Text>
          )}
        </div>
        {children}
      </Stack>
    </Paper>
  )
}

/** 역할별 모집 인원 + 팀장 역할. 같은 역할은 한 줄만 (서버 DUPLICATE_ROLE) */
function RolesInput({
  roles,
  leaderRole,
  errors,
  onChange,
}: {
  roles: RoleRow[]
  leaderRole: SkillCategory | null
  errors: FormErrors
  onChange: (roles: RoleRow[], leaderRole: SkillCategory | null) => void
}) {
  // 역할 목록이 바뀌어서 팀장 역할이 빠지면 팀장 역할 선택도 비운다
  const update = (next: RoleRow[]) => {
    const stillThere = next.some((row) => row.role === leaderRole)
    onChange(next, stillThere ? leaderRole : null)
  }
  const chosen = roles.map((row) => row.role).filter((role): role is SkillCategory => role !== null)

  return (
    <Stack gap="sm">
      {roles.map((row, index) => (
        <Group key={index} align="flex-end" wrap="nowrap">
          <Select
            label={index === 0 ? '역할' : undefined}
            placeholder="역할 선택"
            style={{ flex: 1 }}
            data={ROLE_KEYS.filter((role) => role === row.role || !chosen.includes(role)).map((role) => ({
              value: role,
              label: ROLE_LABELS[role],
            }))}
            value={row.role}
            onChange={(value) =>
              update(roles.map((r, i) => (i === index ? { ...r, role: value as SkillCategory | null } : r)))
            }
          />
          <NumberInput
            label={index === 0 ? '모집 인원 (팀장 포함)' : undefined}
            w={160}
            min={CAPACITY_MIN}
            max={CAPACITY_MAX}
            clampBehavior="strict"
            allowDecimal={false}
            suffix="명"
            value={row.capacity}
            onChange={(value) => update(roles.map((r, i) => (i === index ? { ...r, capacity: value } : r)))}
          />
          <Button
            variant="subtle"
            color="red"
            disabled={roles.length === 1}
            onClick={() => update(roles.filter((_, i) => i !== index))}
          >
            삭제
          </Button>
        </Group>
      ))}
      <Group justify="space-between">
        <Button
          variant="light"
          size="xs"
          disabled={roles.length >= ROLE_KEYS.length}
          onClick={() => update([...roles, { role: null, capacity: 1 }])}
        >
          + 역할 추가
        </Button>
        {errors.roles && (
          <Text size="sm" c="red">
            {errors.roles}
          </Text>
        )}
      </Group>

      <Select
        label="내가 맡을 역할"
        description="팀장도 이 역할의 1자리를 차지해요."
        placeholder={chosen.length ? '역할 선택' : '먼저 모집 역할을 골라 주세요'}
        data={chosen.map((role) => ({ value: role, label: ROLE_LABELS[role] }))}
        value={leaderRole}
        onChange={(value) => onChange(roles, value as SkillCategory | null)}
        error={errors.leaderRole}
        withAsterisk
      />
    </Stack>
  )
}

/** 요구 기술: 필수/우대와 요구 레벨. 같은 기술은 한 번만 (서버 DUPLICATE_SKILL) */
function SkillsInput({
  skills,
  error,
  onChange,
}: {
  skills: SkillRow[]
  error?: string
  onChange: (skills: SkillRow[]) => void
}) {
  const chosenIds = new Set(skills.map((skill) => skill.skillId))
  const options = ROLE_KEYS.map((category) => ({
    group: ROLE_LABELS[category],
    items: SKILLS.filter((skill) => skill.category === category && !chosenIds.has(skill.id)).map((skill) => ({
      value: String(skill.id),
      label: skill.name,
    })),
  })).filter((group) => group.items.length > 0)

  const updateAt = (index: number, patch: Partial<SkillRow>) =>
    onChange(skills.map((skill, i) => (i === index ? { ...skill, ...patch } : skill)))

  return (
    <Stack gap="sm">
      {/* key: 기술을 추가·삭제할 때마다 새로 그려서 방금 고른 기술 이름이 검색창에 남지 않게 한다 */}
      <Select
        key={skills.length}
        label="기술 추가"
        placeholder="기술 이름으로 검색"
        searchable
        selectFirstOptionOnChange // 검색 후 Enter를 누르면 첫 번째 결과가 추가된다 (폼 제출 대신)
        nothingFoundMessage="찾는 기술이 없어요"
        data={options}
        value={null}
        onChange={(value) => {
          if (value) onChange([...skills, { skillId: Number(value), required: true, requiredLevel: DEFAULT_LEVEL }])
        }}
      />

      {skills.map((skill, index) => (
        <Group key={skill.skillId} justify="space-between" wrap="nowrap">
          <Text fw={600} style={{ flex: 1 }}>
            {skillName(skill.skillId)}
          </Text>
          <SegmentedControl
            size="xs"
            data={[
              { value: 'required', label: '필수' },
              { value: 'preferred', label: '우대' },
            ]}
            value={skill.required ? 'required' : 'preferred'}
            onChange={(value) => updateAt(index, { required: value === 'required' })}
          />
          <SegmentedControl
            size="xs"
            data={LEVEL_OPTIONS}
            value={String(skill.requiredLevel)}
            onChange={(value) => updateAt(index, { requiredLevel: Number(value) })}
          />
          <Button variant="subtle" color="red" size="xs" onClick={() => onChange(skills.filter((_, i) => i !== index))}>
            삭제
          </Button>
        </Group>
      ))}

      {skills.length === 0 && (
        <Text size="sm" c="dimmed">
          아직 추가한 기술이 없어요. 필수 기술이 1개 이상 있어야 해요.
        </Text>
      )}
      {error && (
        <Text size="sm" c="red">
          {error}
        </Text>
      )}
    </Stack>
  )
}

function ProjectCreateForm() {
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const [form, setForm] = useState<FormState>(INITIAL_FORM)
  // 처음엔 에러를 숨기고, 등록을 한 번 누른 뒤부터 입력할 때마다 다시 검사해서 보여준다
  const [submitted, setSubmitted] = useState(false)
  const errors = submitted ? validate(form) : {}

  const set = <K extends keyof FormState>(key: K, value: FormState[K]) => setForm((prev) => ({ ...prev, [key]: value }))

  const mutation = useMutation({
    mutationFn: createProject,
    onSuccess: async (project) => {
      // 목록은 다시 불러오게 하고, 상세는 응답을 그대로 넣어서 이동하자마자 보이게 한다
      await queryClient.invalidateQueries({ queryKey: ['projects', 'list'] })
      queryClient.setQueryData(['projects', project.id], project)
      void navigate(`/projects/${project.id}`, { replace: true })
    },
    // 실패하면 lib/queryClient.ts 공통 정책이 서버 메시지로 토스트를 띄운다. 입력값은 그대로 남는다
  })

  const handleSubmit = (event: FormEvent) => {
    event.preventDefault()
    setSubmitted(true)
    if (Object.keys(validate(form)).length > 0) return
    mutation.mutate(toRequest(form))
  }

  return (
    <form onSubmit={handleSubmit} noValidate>
      <Stack gap="lg">
        <Title order={2}>프로젝트 등록</Title>

        <Section title="기본 정보">
          <TextInput
            label="제목"
            placeholder="예: 대학생 스터디 매칭 서비스"
            maxLength={TITLE_MAX}
            value={form.title}
            onChange={(event) => set('title', event.currentTarget.value)}
            error={errors.title}
            withAsterisk
          />
          <Textarea
            label="소개"
            description={`${form.description.length}/${DESCRIPTION_MAX}`}
            placeholder="무엇을 만드는지, 어떤 팀원을 찾는지 적어 주세요"
            autosize
            minRows={5}
            maxLength={DESCRIPTION_MAX}
            value={form.description}
            onChange={(event) => set('description', event.currentTarget.value)}
            error={errors.description}
            withAsterisk
          />
          <Input.Wrapper label="분야" description={`최대 ${MAX_FIELDS}개`} error={errors.fields} withAsterisk>
            <Chip.Group multiple value={form.fields} onChange={(value) => set('fields', value as ProjectField[])}>
              <Group gap="xs" mt={6}>
                {FIELD_OPTIONS.map((option) => (
                  <Chip
                    key={option.value}
                    value={option.value}
                    disabled={form.fields.length >= MAX_FIELDS && !form.fields.includes(option.value)}
                  >
                    {option.label}
                  </Chip>
                ))}
              </Group>
            </Chip.Group>
          </Input.Wrapper>
          <Group grow align="flex-start">
            <TextInput
              type="date"
              label="모집 마감일"
              min={toDateString()}
              value={form.deadline}
              onChange={(event) => set('deadline', event.currentTarget.value)}
              error={errors.deadline}
              withAsterisk
            />
            <TextInput
              type="date"
              label="시작일"
              min={form.deadline || toDateString()}
              value={form.startDate}
              onChange={(event) => set('startDate', event.currentTarget.value)}
              error={errors.startDate}
              withAsterisk
            />
            <TextInput
              type="date"
              label="종료일"
              min={form.startDate || form.deadline || toDateString()}
              value={form.endDate}
              onChange={(event) => set('endDate', event.currentTarget.value)}
              error={errors.endDate}
              withAsterisk
            />
          </Group>
          <Group grow align="flex-start">
            <NumberInput
              label="주당 활동 시간"
              min={HOURS_MIN}
              max={HOURS_MAX}
              clampBehavior="strict"
              allowDecimal={false}
              suffix="시간"
              value={form.weeklyHours}
              onChange={(value) => set('weeklyHours', value)}
              error={errors.weeklyHours}
              withAsterisk
            />
            <Checkbox.Group
              label="활동 시간대"
              value={form.timeSlots}
              onChange={(value) => set('timeSlots', value as TimeSlot[])}
              error={errors.timeSlots}
              withAsterisk
            >
              <Group gap="md" mt={10}>
                {TIME_SLOT_KEYS.map((slot) => (
                  <Checkbox key={slot} value={slot} label={TIME_SLOT_LABELS[slot]} />
                ))}
              </Group>
            </Checkbox.Group>
          </Group>
        </Section>

        <Section title="모집 역할" description="역할별로 몇 명을 모집할지 정해 주세요. 인원에는 팀장도 포함돼요.">
          <RolesInput
            roles={form.roles}
            leaderRole={form.leaderRole}
            errors={errors}
            onChange={(roles, leaderRole) => setForm((prev) => ({ ...prev, roles, leaderRole }))}
          />
        </Section>

        <Section title="요구 기술" description="필수 기술은 추천 점수와 배지에 크게 반영돼요. 요구 레벨 기본값은 Lv.2예요.">
          <SkillsInput skills={form.skills} error={errors.skills} onChange={(skills) => set('skills', skills)} />
        </Section>

        <Group justify="flex-end">
          <Button variant="default" onClick={() => void navigate(-1)} disabled={mutation.isPending}>
            취소
          </Button>
          <Button type="submit" loading={mutation.isPending}>
            등록하기
          </Button>
        </Group>
      </Stack>
    </form>
  )
}

/** 프로젝트 등록·수정 — /projects/new 와 /projects/:projectId/edit 이 같은 화면을 쓴다 (로그인 필요) */
export default function ProjectFormPage() {
  const { projectId } = useParams()
  // TODO(수정 티켓): 기존 값을 불러와 같은 폼을 채운다
  if (projectId !== undefined) return <PagePlaceholder title={`프로젝트 수정 (#${projectId})`} owner="태준" />
  return <ProjectCreateForm />
}
