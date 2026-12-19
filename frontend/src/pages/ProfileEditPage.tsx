import {
  Alert,
  Badge,
  Button,
  Center,
  Checkbox,
  Chip,
  Divider,
  Group,
  NumberInput,
  Paper,
  SegmentedControl,
  Select,
  SimpleGrid,
  Stack,
  Text,
  Textarea,
  TextInput,
  Title,
} from '@mantine/core'
import { notifications } from '@mantine/notifications'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { type FormEvent, type ReactNode, useState } from 'react'
import { useLocation, useNavigate } from 'react-router'
import { type CollabGoal, fetchMyProfile, type MeetingStyle, type Profile, type ProfileUpdateRequest, searchSkills, updateMyProfile } from '../api/profile'
import type { ProjectField, SkillCategory, TimeSlot } from '../api/projects'
import { PageLoader } from '../components/PageLoader'
import { COLLAB_GOAL_LABELS, FIELD_OPTIONS, MEETING_STYLE_LABELS, ROLE_LABELS, TIME_SLOT_LABELS } from '../constants/labels'
import { LEVEL_EXAMPLES, LEVEL_LABELS, LEVEL_OPTIONS } from '../constants/levels'

// 서버(ProfileUpdateRequest)와 같은 제한
const HOURS_MIN = 1
const HOURS_MAX = 40
const MAJOR_MAX = 50
const INTRO_MAX = 200
const GITHUB_MAX = 200
const GITHUB_PREFIX = 'https://github.com/'
const SKILL_MAX = 20
const DEFAULT_LEVEL = 2 // 기획서: 레벨 기본값은 2

const GRADE_OPTIONS = [1, 2, 3, 4, 5, 6].map((grade) => ({value: String(grade), label: `${grade}학년`}))
const ROLE_OPTIONS = (Object.keys(ROLE_LABELS) as SkillCategory[]).map((role) => ({
  value: role,
  label: ROLE_LABELS[role]
}))
const TIME_SLOT_KEYS = Object.keys(TIME_SLOT_LABELS) as TimeSlot[]
// 협업 방식 고르기 선택지 (사용자 테스트 반영). 라벨 표에서 [값, 글자] 목록을 만든다
const GOAL_OPTIONS = (Object.keys(COLLAB_GOAL_LABELS) as CollabGoal[]).map((value) => ({value, label: COLLAB_GOAL_LABELS[value]}))
const MEETING_OPTIONS = (Object.keys(MEETING_STYLE_LABELS) as MeetingStyle[]).map((value) => ({value, label: MEETING_STYLE_LABELS[value]}))
const URL_PREFIX = /^https:\/\//   // 포트폴리오 주소는 https://로 시작해야 한다 (프로필·지원자 상세는 https:// 주소만 링크로 보여 줘서)
const ROLE_KEYS = Object.keys(ROLE_LABELS) as SkillCategory[]

type SkillRow = { skillId: number; name: string; category: SkillCategory; level: number }

type FormState = {
  major: string
  grade: string | null // Select 값은 문자열('1'~'6')
  intro: string
  githubUrl: string
  portfolioUrl: string // 아래 세 칸은 사용자 테스트 반영
  collabGoal: CollabGoal | null
  meetingStyle: MeetingStyle | null
  preferredRole: SkillCategory | null
  weeklyHours: number | string // NumberInput은 비우면 ''를 준다
  timeSlots: TimeSlot[]
  interests: ProjectField[]
  skills: SkillRow[]
}

type FormErrors = Partial<Record<keyof FormState, string>>

/** 서버 프로필 → 폼 값. null은 빈 글자로 바꿔서 입력칸에 넣는다 */
function toForm(profile: Profile): FormState {
  return {
    major: profile.major ?? '',
    grade: profile.grade === null ? null : String(profile.grade),
    intro: profile.intro ?? '',
    githubUrl: profile.githubUrl ?? '',
    portfolioUrl: profile.portfolioUrl ?? '',
    collabGoal: profile.collabGoal,
    meetingStyle: profile.meetingStyle,
    preferredRole: profile.preferredRole,
    weeklyHours: profile.weeklyHours ?? '',
    timeSlots: profile.timeSlots,
    interests: profile.interests,
    skills: profile.skills.map((skill) => ({
      skillId: skill.skillId,
      name: skill.name,
      category: skill.category,
      level: skill.level,
    })),
  }
}

/** 서버가 400으로 막는 규칙을 미리 검사한다. 글자 수는 입력칸 maxLength로 막는다 */
function validate(form: FormState): FormErrors {
  const errors: FormErrors = {}

  const hours = Number(form.weeklyHours)
  if (form.weeklyHours === '' || hours < HOURS_MIN || hours > HOURS_MAX) {
    errors.weeklyHours = `주당 ${HOURS_MIN}~${HOURS_MAX}시간으로 입력해 주세요.`
  }
  if (form.timeSlots.length === 0) errors.timeSlots = '가능한 시간대를 1개 이상 골라 주세요.'

  const github = form.githubUrl.trim()
  if (github !== '' && !github.startsWith(GITHUB_PREFIX)) {
    errors.githubUrl = `${GITHUB_PREFIX}아이디 형식으로 입력해 주세요.`
  }

  const portfolio = form.portfolioUrl.trim()   // 비워도 되지만, 적었다면 링크 형식이어야 누를 수 있다
  if (portfolio !== '' && !URL_PREFIX.test(portfolio)) {
    errors.portfolioUrl = 'https://로 시작하는 주소를 입력해 주세요.'
  }

  return errors
}

/** 빈 글자는 null로 보낸다 (서버에 "안 채움"으로 저장) */
function emptyToNull(value: string): string | null {
  const trimmed = value.trim()
  return trimmed === '' ? null : trimmed
}

/** 검사를 통과한 폼 → 서버 요청 */
function toRequest(form: FormState): ProfileUpdateRequest {
  return {
    major: emptyToNull(form.major),
    grade: form.grade === null ? null : Number(form.grade),
    intro: emptyToNull(form.intro),
    githubUrl: emptyToNull(form.githubUrl),
    preferredRole: form.preferredRole,
    weeklyHours: Number(form.weeklyHours),
    timeSlots: form.timeSlots,
    interests: form.interests,
    // PUT은 통째로 바꾸는 요청이라, 기술을 빼고 보내면 서버에서 기술이 전부 지워진다
    skills: form.skills.map((skill) => ({skillId: skill.skillId, level: skill.level})),
    portfolioUrl: emptyToNull(form.portfolioUrl),
    collabGoal: form.collabGoal,
    meetingStyle: form.meetingStyle,
  }
}

/** 제목 + 칸 묶음 */
function Section({title, children}: { title: string; children: ReactNode }) {
  return (
    <Stack gap="sm">
      <Title order={4}>{title}</Title>
      {children}
    </Stack>
  )
}

/** 레벨 1~4의 뜻. 기술을 고른 뒤 레벨 버튼을 누를 때 참고하도록 목록 바로 위에 한 번만 보여 준다 */
function LevelGuide() {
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

/**
 * 보유 기술: 검색해서 추가 → 레벨 고르기 → 삭제.
 * 기술은 44개뿐이라 처음에 전체를 한 번 받아 두고, 검색은 브라우저에서 거른다 (글자마다 요청하지 않게)
 */
function SkillsInput({skills, onChange}: { skills: SkillRow[]; onChange: (skills: SkillRow[]) => void }) {
  const {data: allSkills = [], isPending, isError} = useQuery({
    queryKey: ['skills'],
    queryFn: ({signal}) => searchSkills('', signal),
    staleTime: Infinity, // 기술 목록은 서버가 시작할 때 넣고 바뀌지 않는다
  })

  // 이미 고른 기술은 목록에서 빼고, 분류(백엔드·프론트엔드…)별로 묶는다
  const chosenIds = new Set(skills.map((skill) => skill.skillId))
  const options = ROLE_KEYS.map((category) => ({
    group: ROLE_LABELS[category],
    items: allSkills
      .filter((skill) => skill.category === category && !chosenIds.has(skill.id))
      .map((skill) => ({value: String(skill.id), label: skill.name})),
  })).filter((group) => group.items.length > 0)

  const full = skills.length >= SKILL_MAX

  const add = (value: string | null) => {
    const skill = allSkills.find((item) => String(item.id) === value)
    if (skill) {
      onChange([...skills, {skillId: skill.id, name: skill.name, category: skill.category, level: DEFAULT_LEVEL}])
    }
  }

  const changeLevel = (skillId: number, level: number) =>
    onChange(skills.map((skill) => (skill.skillId === skillId ? {...skill, level} : skill)))

  const remove = (skillId: number) => onChange(skills.filter((skill) => skill.skillId !== skillId))

  return (
    <Stack gap="sm">
      {/* key: 추가·삭제할 때마다 새로 그려서 방금 고른 기술 이름이 검색창에 남지 않게 한다 */}
      <Select
        key={skills.length}
        label="기술 추가"
        description={`${skills.length}/${SKILL_MAX}개 · 추가하면 Lv.${DEFAULT_LEVEL}로 시작해요`}
        placeholder={full ? `${SKILL_MAX}개를 모두 채웠어요` : '기술 이름으로 검색'}
        searchable
        selectFirstOptionOnChange // 검색 후 Enter를 누르면 폼 제출 대신 첫 번째 결과가 추가된다
        nothingFoundMessage="찾는 기술이 없어요"
        data={options}
        value={null}
        onChange={add}
        disabled={isPending || isError || full}
        error={isError ? '기술 목록을 불러오지 못했어요. 새로고침해 주세요.' : undefined}
      />

      {skills.length === 0 ? (
        <Paper withBorder radius="md" p="lg" style={{borderStyle: 'dashed'}}>
          <Text size="sm" c="dimmed" ta="center">
            아직 추가한 기술이 없어요. 기술이 1개 이상 있어야 프로젝트 추천을 받을 수 있어요.
          </Text>
        </Paper>
      ) : (
        <>
          <LevelGuide/>
          {/* 고른 기술을 상자 하나에 모으고 줄 사이에 구분선을 넣는다: 이름·분류 | 레벨 | 삭제 */}
          <Paper withBorder radius="md">
            {skills.map((skill, index) => (
              <div key={skill.skillId}>
                {index > 0 && <Divider/>}
                <Group justify="space-between" wrap="nowrap" px="md" py="xs">
                  <Group gap="xs" wrap="nowrap" style={{flex: 1}}>
                    <Text fw={600}>{skill.name}</Text>
                    <Badge size="sm" variant="light" color="gray" tt="none">
                      {ROLE_LABELS[skill.category]}
                    </Badge>
                  </Group>
                  <SegmentedControl
                    size="xs"
                    data={LEVEL_OPTIONS}
                    value={String(skill.level)}
                    onChange={(value) => changeLevel(skill.skillId, Number(value))}
                  />
                  <Button variant="subtle" color="red" size="xs"
                          onClick={() => remove(skill.skillId)}>
                    삭제
                  </Button>
                </Group>
              </div>
            ))}
          </Paper>
        </>
      )}
    </Stack>
  )
}

/** 편집 폼. 프로필을 다 불러온 뒤에 그려서 처음 값(useState)을 서버 값으로 채운다 */
function ProfileForm({profile}: { profile: Profile }) {
  const navigate = useNavigate()
  const location = useLocation()
  // 로그인 화면이 넘겨 준 "원래 가려던 화면". 편집 화면 자신이면 무시한다 (저장 후 다시 여기에 머물게 되므로)
  const from: string | undefined = location.state?.from?.pathname
  const backTo = from && from !== '/profile/edit' ? from : null
  const queryClient = useQueryClient()
  const [form, setForm] = useState<FormState>(() => toForm(profile))
  // 처음엔 에러를 숨기고, 저장을 한 번 누른 뒤부터 입력할 때마다 다시 검사해서 보여 준다
  const [submitted, setSubmitted] = useState(false)
  const errors = submitted ? validate(form) : {}

  const set = <K extends keyof FormState>(key: K, value: FormState[K]) => setForm((prev) => ({...prev, [key]: value}))

  const mutation = useMutation({
    mutationFn: updateMyProfile,
    onSuccess: (saved) => {
      // 응답이 바뀐 프로필 전체라서 다시 조회하지 않고 캐시에 바로 넣는다
      queryClient.setQueryData(['users', 'me'], saved)
      queryClient.setQueryData(['users', saved.userId], saved)
      notifications.show({color: 'teal', message: '프로필을 저장했어요.'})
      void navigate(backTo ?? `/users/${saved.userId}`) // 원래 가려던 화면이 있으면 거기로, 없으면 내 프로필 보기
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
        <Title order={2}>프로필 편집</Title>

        {!profile.profileComplete && (
          <Alert color="blue" variant="light" title="프로필을 채우면 프로젝트 추천을 받을 수 있어요">
            기술 1개 이상, 주당 가능 시간, 가능한 시간대를 입력해 주세요.
          </Alert>
        )}

        <Section title="기본 정보">
          <Group grow align="flex-start">
            <TextInput
              label="학과"
              placeholder="예: 컴퓨터공학과"
              maxLength={MAJOR_MAX}
              value={form.major}
              onChange={(event) => set('major', event.currentTarget.value)}
            />
            <Select
              label="학년"
              placeholder="선택"
              data={GRADE_OPTIONS}
              clearable
              value={form.grade}
              onChange={(value) => set('grade', value)}
            />
          </Group>
          <Textarea
            label="한 줄 소개"
            description={`${form.intro.length}/${INTRO_MAX}`}
            placeholder="예: 백엔드를 공부하고 있고, 끝까지 함께할 팀을 찾고 있어요"
            autosize
            minRows={2}
            maxLength={INTRO_MAX}
            value={form.intro}
            onChange={(event) => set('intro', event.currentTarget.value)}
          />
          <TextInput
            label="GitHub"
            placeholder={`${GITHUB_PREFIX}아이디`}
            maxLength={GITHUB_MAX}
            value={form.githubUrl}
            onChange={(event) => set('githubUrl', event.currentTarget.value)}
            error={errors.githubUrl}
          />
          <Select
            label="희망 역할"
            placeholder="선택"
            data={ROLE_OPTIONS}
            clearable
            value={form.preferredRole}
            onChange={(value) => set('preferredRole', value as SkillCategory | null)}
          />
        </Section>

        <Section title="보유 기술">
          <SkillsInput skills={form.skills} onChange={(skills) => set('skills', skills)}/>
        </Section>

        <Section title="참여 가능 시간">
          <Group grow align="flex-start">
            <NumberInput
              label="주당 가능 시간"
              description={`${HOURS_MIN}~${HOURS_MAX}시간`}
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
              label="가능한 시간대"
              value={form.timeSlots}
              onChange={(value) => set('timeSlots', value as TimeSlot[])}
              error={errors.timeSlots}
              withAsterisk
            >
              <Group gap="md" mt={10}>
                {TIME_SLOT_KEYS.map((slot) => (
                  <Checkbox key={slot} value={slot} label={TIME_SLOT_LABELS[slot]}/>
                ))}
              </Group>
            </Checkbox.Group>
          </Group>
        </Section>

        {/* 팀장이 기술 레벨 말고도 작업 이력과 협업 방식을 보고 고를 수 있게 (12/19 사용자 테스트 반영). 모두 선택 입력 */}
        <Section title="작업 이력·협업 방식">
          <TextInput
            label="포트폴리오"
            description="노션·블로그 등 작업 이력을 볼 수 있는 링크 (선택)"
            placeholder="https://"
            maxLength={GITHUB_MAX}
            value={form.portfolioUrl}
            onChange={(event) => set('portfolioUrl', event.currentTarget.value)}
            error={errors.portfolioUrl}
          />
          <Group grow align="flex-start">
            <Select
              label="팀 프로젝트 목표"
              placeholder="선택"
              data={GOAL_OPTIONS}
              clearable
              value={form.collabGoal}
              onChange={(value) => set('collabGoal', value as CollabGoal | null)}
            />
            <Select
              label="선호 회의 방식"
              placeholder="선택"
              data={MEETING_OPTIONS}
              clearable
              value={form.meetingStyle}
              onChange={(value) => set('meetingStyle', value as MeetingStyle | null)}
            />
          </Group>
        </Section>

        <Section title="관심 분야">
          <Chip.Group multiple value={form.interests}
                      onChange={(value) => set('interests', value as ProjectField[])}>
            <Group gap="xs">
              {FIELD_OPTIONS.map((option) => (
                <Chip key={option.value} value={option.value}>
                  {option.label}
                </Chip>
              ))}
            </Group>
          </Chip.Group>
        </Section>

        <Group justify="flex-end">
          <Button
            variant="default"
            onClick={() => void navigate(`/users/${profile.userId}`)}
            disabled={mutation.isPending}
          >
            취소
          </Button>
          <Button type="submit" loading={mutation.isPending}>
            저장하기
          </Button>
        </Group>
      </Stack>
    </form>
  )
}

/** 프로필 편집 (/profile/edit, 로그인 필요). 내 프로필을 불러온 뒤 폼을 그린다 */
export default function ProfileEditPage() {
  const {data: profile, isPending, isError, error, refetch, isFetching} = useQuery({
    queryKey: ['users', 'me'],
    queryFn: ({signal}) => fetchMyProfile(signal),
    meta: {handlesError: true},
  })

  if (isError) {
    return (
      <Center h={240}>
        <Stack align="center" gap="xs">
          <Text fw={600}>프로필을 불러오지 못했어요</Text>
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

  if (isPending) return <PageLoader/>

  return <ProfileForm profile={profile}/>
}