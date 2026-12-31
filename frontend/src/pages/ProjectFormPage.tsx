import {
  Button,
  Center,
  Checkbox,
  Chip,
  Group,
  Input,
  Modal,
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
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState, type FormEvent, type ReactNode } from 'react'
import { flushSync } from 'react-dom'
import { useNavigate, useParams } from 'react-router'
import {
  createProject,
  fetchProject,
  updateProject,
  type ProjectCreateRequest,
  type ProjectDetail,
  type ProjectField,
  type ProjectUpdateRequest,
  type SkillCategory,
  type TimeSlot,
} from '../api/projects'
import { PageLoader } from '../components/PageLoader'
import { LevelGuide } from '../components/profile/LevelGuide'
import { FIELD_OPTIONS, ROLE_LABELS, TIME_SLOT_LABELS } from '../constants/labels'
import { SKILLS, skillName } from '../constants/skills'
import { toDateString } from '../lib/date'
import NotFoundPage from './NotFoundPage'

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

/** 화면에 보이는 순서. 에러가 여러 개일 때 가장 위의 칸을 찾는 데 쓴다 */
const FIELD_ORDER: (keyof FormState)[] = [
  'title',
  'description',
  'fields',
  'deadline',
  'startDate',
  'endDate',
  'weeklyHours',
  'timeSlots',
  'roles',
  'leaderRole',
  'skills',
]

/** 에러가 있는 첫 칸을 화면 가운데로 옮기고 커서를 넣는다. 칸은 data-field 이름으로 찾는다 */
function focusFirstError(formElement: HTMLFormElement, errors: FormErrors) {
  const first = FIELD_ORDER.find((key) => errors[key])
  const target = formElement.querySelector<HTMLElement>(`[data-field="${first}"]`)
  if (!target) return
  // 분야·시간대처럼 여러 개를 묶은 칸은 상자에 이름이 붙어 있어서, 그 안의 첫 번째 입력에 커서를 넣는다
  const input = target.matches('input, textarea') ? target : target.querySelector<HTMLElement>('input')
  input?.focus({ preventScroll: true })
  target.scrollIntoView({ block: 'center' })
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

/** 검사를 통과한 폼 → 수정 요청 (등록 요청에서 팀장 역할만 빠진 모양) */
function toUpdateRequest(form: FormState): ProjectUpdateRequest {
  return {
    title: form.title.trim(),
    description: form.description.trim(),
    fields: form.fields,
    deadline: form.deadline,
    startDate: form.startDate,
    endDate: form.endDate,
    weeklyHours: Number(form.weeklyHours),
    timeSlots: form.timeSlots,
    roles: form.roles.map((row) => ({ role: row.role as SkillCategory, capacity: Number(row.capacity) })),
    skills: form.skills,
  }
}

/** 검사를 통과한 폼 → 등록 요청 */
function toRequest(form: FormState): ProjectCreateRequest {
  return { ...toUpdateRequest(form), leaderRole: form.leaderRole as SkillCategory }
}

/** 불러온 공고 → 폼. 팀장 역할은 팀원 중 팀장의 역할로 채운다 (수정 화면에서는 바꿀 수 없음) */
function toForm(project: ProjectDetail): FormState {
  return {
    title: project.title,
    description: project.description,
    fields: project.fields,
    deadline: project.deadline,
    startDate: project.startDate,
    endDate: project.endDate,
    weeklyHours: project.weeklyHours,
    timeSlots: project.timeSlots,
    leaderRole: project.members.find((member) => member.leader)?.role ?? null,
    roles: project.roles.map((role) => ({ role: role.role, capacity: role.capacity })),
    skills: project.skills.map((skill) => ({
      skillId: skill.skillId,
      required: skill.required,
      requiredLevel: skill.requiredLevel,
    })),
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

/**
 * 역할별 모집 인원 + 팀장 역할. 같은 역할은 한 줄만 (서버 DUPLICATE_ROLE).
 * lockLeaderRole(수정 화면): 팀장 역할과 그 역할 줄은 바꾸거나 지울 수 없다 (팀장이 그 자리를 차지하고 있음)
 */
function RolesInput({
                      roles,
                      leaderRole,
                      lockLeaderRole = false,
                      errors,
                      onChange,
                    }: {
  roles: RoleRow[]
  leaderRole: SkillCategory | null
  lockLeaderRole?: boolean
  errors: FormErrors
  onChange: (roles: RoleRow[], leaderRole: SkillCategory | null) => void
}) {
  // 역할 목록이 바뀌어서 팀장 역할이 빠지면 팀장 역할 선택도 비운다
  const update = (next: RoleRow[]) => {
    const stillThere = next.some((row) => row.role === leaderRole)
    onChange(next, stillThere ? leaderRole : null)
  }
  // 에러가 난 줄에만 이름을 붙여서, 등록에 실패하면 그 줄로 커서가 간다
  const errorField = (wrong: boolean) => (errors.roles && wrong ? 'roles' : undefined)
  const chosen = roles.map((row) => row.role).filter((role): role is SkillCategory => role !== null)

  return (
    <Stack gap="sm">
      {roles.map((row, index) => {
        const lockedRow = lockLeaderRole && row.role === leaderRole
        return (
          <Group key={index} align="flex-end" wrap="nowrap">
            <Select
              data-field={errorField(row.role === null)}
              label={index === 0 ? '역할' : undefined}
              placeholder="역할 선택"
              style={{ flex: 1 }}
              disabled={lockedRow}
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
              data-field={errorField(row.capacity === '' || Number(row.capacity) < CAPACITY_MIN)}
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
              disabled={roles.length === 1 || lockedRow}
              onClick={() => update(roles.filter((_, i) => i !== index))}
            >
              삭제
            </Button>
          </Group>
        )
      })}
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
        data-field="leaderRole"
        label="내가 맡을 역할"
        description={lockLeaderRole ? '팀장 역할은 등록한 뒤에는 바꿀 수 없어요.' : '팀장도 이 역할의 1자리를 차지해요.'}
        disabled={lockLeaderRole}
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
        data-field="skills"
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

      {skills.length > 0 && <LevelGuide />}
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

/** 등록·수정이 같이 쓰는 폼. 검사를 통과하면 폼 값을 onSubmit으로 넘긴다 */
function ProjectForm({
                       title,
                       submitText,
                       initial,
                       lockLeaderRole = false,
                       pending,
                       onSubmit,
                     }: {
  title: string
  submitText: string
  initial: FormState
  lockLeaderRole?: boolean
  pending: boolean
  onSubmit: (form: FormState) => void
}) {
  const navigate = useNavigate()
  const [form, setForm] = useState<FormState>(initial)
  // 처음엔 에러를 숨기고, 등록을 한 번 누른 뒤부터 입력할 때마다 다시 검사해서 보여준다
  const [submitted, setSubmitted] = useState(false)
  const errors = submitted ? validate(form) : {}
  const errorCount = Object.keys(errors).length
  // 취소를 누를 때 비교할 처음 값. 수정 화면은 공고를 다시 불러오면 initial이 바뀔 수 있어서 처음 것을 잡아 둔다
  const [startForm] = useState(initial)
  const [leaveOpened, setLeaveOpened] = useState(false)

  const set = <K extends keyof FormState>(key: K, value: FormState[K]) => setForm((prev) => ({ ...prev, [key]: value }))

  const handleSubmit = (event: FormEvent) => {
    event.preventDefault()
    const formElement = event.currentTarget as HTMLFormElement
    const found = validate(form)
    // 에러 글자를 화면에 먼저 그린 뒤(flushSync) 그 칸으로 옮겨야 위치가 밀리지 않는다
    flushSync(() => setSubmitted(true))
    if (Object.keys(found).length > 0) {
      focusFirstError(formElement, found)
      return
    }
    onSubmit(form)
  }

  // 쓰던 내용이 있으면 나가기 전에 한 번 물어본다
  const handleCancel = () => {
    if (JSON.stringify(form) === JSON.stringify(startForm)) void navigate(-1)
    else setLeaveOpened(true)
  }

  return (
    <form onSubmit={handleSubmit} noValidate>
      <Stack gap="lg">
        <Title order={2}>{title}</Title>

        <Section title="기본 정보">
          <TextInput
            data-field="title"
            label="제목"
            placeholder="예: 대학생 스터디 매칭 서비스"
            maxLength={TITLE_MAX}
            value={form.title}
            onChange={(event) => set('title', event.currentTarget.value)}
            error={errors.title}
            withAsterisk
          />
          <Textarea
            data-field="description"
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
              <Group data-field="fields" gap="xs" mt={6}>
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
          {/* 모집 마감일과 활동 기간을 서로 다른 상자로 나눈다.
              한 줄에 날짜 칸 3개가 나란히 있으면 헷갈린다는 의견이 있었다 (사용자 테스트 반영) */}
          <Paper withBorder p="sm" radius="md">
            <Text size="sm" fw={600}>모집</Text>
            <Text size="xs" c="dimmed" mb={6}>
              이날까지 지원을 받아요
            </Text>
            <TextInput
              type="date"
              data-field="deadline"
              label="모집 마감일"
              maw={240}
              min={toDateString()}
              value={form.deadline}
              onChange={(event) => set('deadline', event.currentTarget.value)}
              error={errors.deadline}
              withAsterisk
            />
          </Paper>
          <Paper withBorder p="sm" radius="md">
            <Text size="sm" fw={600}>활동 기간</Text>
            <Text size="xs" c="dimmed" mb={6}>
              팀이 실제로 함께 일하는 기간이에요. 모집 마감일 이후로 골라 주세요
            </Text>
            <Group grow align="flex-start">
              <TextInput
                type="date"
                data-field="startDate"
                label="시작일"
                min={form.deadline || toDateString()}
                value={form.startDate}
                onChange={(event) => set('startDate', event.currentTarget.value)}
                error={errors.startDate}
                withAsterisk
              />
              <TextInput
                type="date"
                data-field="endDate"
                label="종료일"
                min={form.startDate || form.deadline || toDateString()}
                value={form.endDate}
                onChange={(event) => set('endDate', event.currentTarget.value)}
                error={errors.endDate}
                withAsterisk
              />
            </Group>
          </Paper>
          <Group grow align="flex-start">
            <NumberInput
              data-field="weeklyHours"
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
              data-field="timeSlots"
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
            lockLeaderRole={lockLeaderRole}
            errors={errors}
            onChange={(roles, leaderRole) => setForm((prev) => ({ ...prev, roles, leaderRole }))}
          />
        </Section>

        <Section title="요구 기술" description="필수 기술은 추천 점수와 배지에 크게 반영돼요. 요구 레벨 기본값은 Lv.2예요.">
          <SkillsInput skills={form.skills} error={errors.skills} onChange={(skills) => set('skills', skills)} />
        </Section>

        <Group justify="flex-end">
          {errorCount > 0 && (
            <Text size="sm" c="red" role="alert">
              고칠 칸이 {errorCount}개 있어요
            </Text>
          )}
          <Button variant="default" onClick={handleCancel} disabled={pending}>
            취소
          </Button>
          <Button type="submit" loading={pending}>
            {submitText}
          </Button>
        </Group>
      </Stack>

      <Modal opened={leaveOpened} onClose={() => setLeaveOpened(false)} title="작성을 그만둘까요?" centered>
        <Stack gap="md">
          <Text size="sm">지금 나가면 입력한 내용이 사라져요.</Text>
          <Group justify="flex-end">
            <Button variant="default" onClick={() => setLeaveOpened(false)}>
              계속 쓰기
            </Button>
            <Button color="red" onClick={() => void navigate(-1)}>
              나가기
            </Button>
          </Group>
        </Stack>
      </Modal>
    </form>
  )
}

/** 공고 등록 (/projects/new) */
function ProjectCreatePage() {
  const navigate = useNavigate()
  const queryClient = useQueryClient()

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

  return (
    <ProjectForm
      title="프로젝트 등록"
      submitText="등록하기"
      initial={INITIAL_FORM}
      pending={mutation.isPending}
      onSubmit={(form) => mutation.mutate(toRequest(form))}
    />
  )
}

/**
 * 공고 수정 (/projects/:projectId/edit). 기존 공고를 불러와 같은 폼을 채운다.
 * 모집 중일 때만 고칠 수 있다 (서버 409 PROJECT_011). 팀장이 아니면 저장할 때 서버가 403
 */
function ProjectEditPage({ projectId }: { projectId: number }) {
  const navigate = useNavigate()
  const queryClient = useQueryClient()

  // 상세 화면과 같은 키라서, 상세에서 들어오면 기다리지 않고 바로 채운다
  const { data: project, isPending, isError, error, refetch, isFetching } = useQuery({
    queryKey: ['projects', projectId],
    queryFn: ({ signal }) => fetchProject(projectId, signal),
    meta: { handlesError: true },
  })

  const mutation = useMutation({
    mutationFn: (form: FormState) => updateProject(projectId, toUpdateRequest(form)),
    onSuccess: async (saved) => {
      // 등록과 같다: 목록은 다시 불러오고, 상세는 응답으로 바꿔서 이동하자마자 고친 내용이 보이게 한다
      await queryClient.invalidateQueries({ queryKey: ['projects', 'list'] })
      queryClient.setQueryData(['projects', saved.id], saved)
      void navigate(`/projects/${saved.id}`, { replace: true })
    },
    // 실패(지원자가 있는 역할 삭제, 찬 자리보다 적은 정원 등)는 공통 토스트가 서버 메시지를 보여 준다
  })

  if (error?.status === 404) return <NotFoundPage />
  if (isError) {
    return (
      <Center h={240}>
        <Stack align="center" gap="xs">
          <Text fw={600}>프로젝트를 불러오지 못했어요</Text>
          <Text c="dimmed" size="sm">
            {error.message}
          </Text>
          <Button variant="light" loading={isFetching} onClick={() => void refetch()}>
            다시 시도
          </Button>
        </Stack>
      </Center>
    )
  }
  if (isPending) return <PageLoader />

  if (project.status !== 'RECRUITING') {
    return (
      <Center h={240}>
        <Stack align="center" gap="xs">
          <Text fw={600}>모집 중인 공고만 고칠 수 있어요</Text>
          <Button variant="light" onClick={() => void navigate(`/projects/${projectId}`)}>
            공고로 돌아가기
          </Button>
        </Stack>
      </Center>
    )
  }

  // 다 불러온 뒤에 폼을 그린다 (폼의 useState 처음 값은 처음 그릴 때 한 번만 정해짐)
  return (
    <ProjectForm
      title="프로젝트 수정"
      submitText="수정하기"
      initial={toForm(project)}
      lockLeaderRole
      pending={mutation.isPending}
      onSubmit={(form) => mutation.mutate(form)}
    />
  )
}

/** 프로젝트 등록·수정 — /projects/new 와 /projects/:projectId/edit 이 같은 화면을 쓴다 (로그인 필요) */
export default function ProjectFormPage() {
  const params = useParams()
  if (params.projectId === undefined) return <ProjectCreatePage />

  const projectId = Number(params.projectId)
  if (!Number.isInteger(projectId) || projectId <= 0) return <NotFoundPage />
  return <ProjectEditPage projectId={projectId} />
}