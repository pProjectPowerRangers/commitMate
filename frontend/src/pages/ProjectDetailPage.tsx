import {
  Anchor,
  Avatar,
  Badge,
  Button,
  Card,
  Center,
  Grid,
  Group,
  Progress,
  Stack,
  Text,
  Title,
  Tooltip,
} from '@mantine/core'
import { useQuery } from '@tanstack/react-query'
import { useState, type ReactNode } from 'react'
import { Link, useLocation, useNavigate, useParams } from 'react-router'
import { fetchMyApplications, type ApplicationStatus } from '../api/me'
import { fetchMyProfile } from '../api/profile'
import { fetchProject, type ProjectDetail, type TeamMember } from '../api/projects'
import { useSession } from '../auth/useSession'
import { PageLoader } from '../components/PageLoader'
import { ProjectQuestions } from '../components/project/ProjectQuestions'
import { SkillBadges } from '../components/project/SkillBadges'
import { ApplyModal } from '../features/applications/ApplyModal'
import { MyMatchCard } from '../features/my-match/MyMatchCard'
import { FIELD_LABELS, ROLE_LABELS, STATUS_COLORS, STATUS_LABELS, TIME_SLOT_LABELS } from '../constants/labels'
import { dDayLabel, daysUntil, shortDate } from '../lib/date'
import NotFoundPage from './NotFoundPage'

function Section({ title, children }: { title: string; children: ReactNode }) {
  return (
    <Stack gap="sm">
      <Title order={4}>{title}</Title>
      {children}
    </Stack>
  )
}

/** 현재 팀 구성. TODO(A-1 머지 후): 서버가 이름을 주면 "사용자 #id" 대신 이름 */
function MemberList({ members }: { members: TeamMember[] }) {
  return (
    <Stack gap="xs">
      {members.map((member) => (
        <Group key={member.userId} gap="sm">
          <Avatar radius="xl" color={member.leader ? 'blue' : 'gray'}>
            {ROLE_LABELS[member.role].slice(0, 1)}
          </Avatar>
          <div>
            <Group gap={6}>
              <Anchor component={Link} to={`/users/${member.userId}`} fw={600} size="sm">
                사용자 #{member.userId}
              </Anchor>
              {member.leader && (
                <Badge size="xs" variant="light">
                  팀장
                </Badge>
              )}
            </Group>
            <Text size="xs" c="dimmed">
              {ROLE_LABELS[member.role]}
            </Text>
          </div>
        </Group>
      ))}
    </Stack>
  )
}

/** 역할별 모집 현황: 정원 대비 찬 자리 */
function RoleStatus({ project }: { project: ProjectDetail }) {
  return (
    <Stack gap="sm">
      {project.roles.map((role) => (
        <div key={role.role}>
          <Group justify="space-between" mb={4}>
            <Text size="sm" fw={600}>
              {ROLE_LABELS[role.role]}
            </Text>
            <Text size="sm" c={role.remaining > 0 ? 'teal' : 'dimmed'}>
              {role.filled}/{role.capacity} · {role.remaining > 0 ? `${role.remaining}자리 남음` : '마감'}
            </Text>
          </Group>
          <Progress value={(role.filled / role.capacity) * 100} color={role.remaining > 0 ? 'teal' : 'gray'} size="sm" />
        </div>
      ))}
    </Stack>
  )
}

/** 이미 낸 지원서의 상태별 버튼 글자. 취소(CANCELED)는 다시 지원할 수 있어서 여기에 없다 → 지원하기 버튼이 그대로 보인다 */
const APPLIED_LABELS: Partial<Record<ApplicationStatus, string>> = {
  PENDING: '지원함 · 검토 중',
  APPROVED: '지원함 · 승인됨',
  REJECTED: '지원함 · 거절됨',
}

/** 이미 지원한 공고: 다시 지원하는 대신 지원 내역(마이페이지)으로 가는 길을 보여 준다 */
function AppliedStatus({ label }: { label: string }) {
  return (
    <Stack gap={6}>
      <Button fullWidth size="md" disabled>
        {label}
      </Button>
      <Anchor component={Link} to="/mypage" size="sm" ta="center">
        내 지원 내역 보기
      </Anchor>
    </Stack>
  )
}

/**
 * 지원하기 버튼. 로그인 상태면 지원하기 모달(C-5 features/applications/ApplyModal)을 연다.
 * 로그인이 필요한 동작이라 누르기 전에 로그인 상태를 본다 (프론트 README "로그인 상태" 권장안)
 * 이미 지원했거나 보유 기술이 없으면 누르기 전에 알려 준다. 서버도 같은 규칙으로 막는다 (409 APPLY_005·006, 400 APPLY_012)
 */
function ApplyButton({ project, hasSkills }: { project: ProjectDetail; hasSkills: boolean }) {
  const { status } = useSession()
  const navigate = useNavigate()
  const location = useLocation()
  // 지원하기 모달이 열렸는지
  const [applyOpened, setApplyOpened] = useState(false)
  // 이 공고에 이미 지원했는지. 마이페이지의 지원 내역과 같은 API·같은 키라서 한쪽에서 바뀌면 같이 바뀐다
  const applications = useQuery({
    queryKey: ['me', 'applications'],
    queryFn: ({ signal }) => fetchMyApplications(signal),
    enabled: status === 'authenticated',
    meta: { handlesError: true }, // 실패하면 평소처럼 지원하기 버튼을 보여 준다. 중복 지원은 서버가 막는다
  })
  const myApplication = applications.data?.find((item) => item.project.id === project.id)
  const appliedLabel = myApplication && APPLIED_LABELS[myApplication.status]

  const open = project.status === 'RECRUITING' && daysUntil(project.deadline) >= 0
  const hasSeat = project.roles.some((role) => role.remaining > 0)

  // 모집이 끝난 뒤에도 내 지원 결과는 보이게, 마감 안내보다 먼저 확인한다
  if (status === 'authenticated' && appliedLabel) return <AppliedStatus label={appliedLabel} />
  if (!open || !hasSeat) {
    return (
      <Button fullWidth size="md" disabled>
        {open ? '남은 자리가 없어요' : '모집이 끝났어요'}
      </Button>
    )
  }
  // 꺼진 쿼리도 pending이라 로그인 상태와 같이 본다
  if (status === 'checking' || (status === 'authenticated' && applications.isPending)) {
    return (
      <Button fullWidth size="md" loading>
        지원하기
      </Button>
    )
  }
  if (status === 'anonymous') {
    return (
      <Button fullWidth size="md" onClick={() => void navigate('/login', { state: { from: location } })}>
        로그인하고 지원하기
      </Button>
    )
  }
  if (status === 'unavailable') {
    return (
      <Tooltip label="상단의 '다시 연결' 후 다시 시도해 주세요" withArrow>
        <Button fullWidth size="md" disabled>
          지원하기
        </Button>
      </Tooltip>
    )
  }
  // 기술이 없으면 지원 동기를 다 쓴 뒤에야 막히므로 먼저 프로필로 보낸다. from을 넘겨서 저장하면 이 공고로 돌아온다
  if (!hasSkills) {
    return (
      <Stack gap={6}>
        <Button fullWidth size="md" component={Link} to="/profile/edit" state={{ from: location }}>
          기술 등록하고 지원하기
        </Button>
        <Text size="xs" c="dimmed" ta="center">
          보유 기술을 1개 이상 등록해야 지원할 수 있어요.
        </Text>
      </Stack>
    )
  }
  // 로그인 상태면 지원하기 모달 (C-5)
  return (
    <>
      <Button fullWidth size="md" onClick={() => setApplyOpened(true)}>
        지원하기
      </Button>
      <ApplyModal
        opened={applyOpened}
        onClose={() => setApplyOpened(false)}
        projectId={project.id}
        roles={project.roles}
      />
    </>
  )
}

/**
 * 팀장에게만 보이는 버튼. 지원자 관리·상단 노출 결제는 관리 화면(/manage)에 있다.
 * 공고 수정은 모집 중일 때만 보인다 (서버도 모집 중이 아니면 409 PROJECT_011).
 * 서버도 팀장이 아니면 403을 주므로, 이 버튼은 길 안내만 한다
 */
function LeaderActions({ project }: { project: ProjectDetail }) {
  return (
    <Stack gap="xs">
      <Button fullWidth size="md" component={Link} to={`/projects/${project.id}/manage`}>
        지원자 관리 · 상단 노출
      </Button>
      {project.status === 'RECRUITING' && (
        <Button fullWidth variant="default" component={Link} to={`/projects/${project.id}/edit`}>
          공고 수정
        </Button>
      )}
    </Stack>
  )
}

/** 프로젝트 상세 — 소개, 요구 기술, 현재 팀 구성, 내 매칭 미리보기, 지원하기 (팀장이면 관리 버튼) */
export default function ProjectDetailPage() {
  const { projectId: rawId } = useParams()
  const projectId = Number(rawId)
  const validId = Number.isInteger(projectId) && projectId > 0
  const { status } = useSession()

  const { data: project, isPending, isError, error, refetch, isFetching } = useQuery({
    queryKey: ['projects', projectId],
    queryFn: ({ signal }) => fetchProject(projectId, signal),
    enabled: validId,
    meta: { handlesError: true },
  })

  // 내가 팀장·팀원인지 알려고 내 정보를 불러온다. 공개 화면이라 로그인했을 때만 부른다 (checking 중에 부르면 401)
  const {
    data: me,
    isPending: meLoading,
    isError: meFailed,
    refetch: refetchMe,
    isFetching: meFetching,
  } = useQuery({
    queryKey: ['users', 'me'],
    queryFn: ({ signal }) => fetchMyProfile(signal),
    enabled: status === 'authenticated',
    meta: { handlesError: true }, // 실패하면 카드에 "다시 불러오기" 버튼을 보여 주니까 토스트는 띄우지 않는다
  })

  if (!validId || error?.status === 404) return <NotFoundPage />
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

  const open = project.status === 'RECRUITING' && daysUntil(project.deadline) >= 0
  const isLeader = me !== undefined && me.userId === project.leaderId
  // 팀원은 지원해도 승인 때 409(TEAM_001)로 막히니까 지원 버튼을 보여 주지 않는다. members에는 팀장도 들어 있다
  const isMember = me !== undefined && project.members.some((member) => member.userId === me.userId)
  // 로그인했으면 내 정보가 와야 팀장·팀원을 안다. 꺼진 쿼리도 pending이라 로그인 상태와 같이 본다
  const waitingMe = status === 'authenticated' && meLoading
  const missingMe = status === 'authenticated' && meFailed

  // 카드 아래 버튼: 내 정보 대기·실패 → 팀장 → 팀원 → 그 외 지원하기 (팀장도 팀원이라 순서가 중요)
  let cardAction: ReactNode
  if (waitingMe) {
    cardAction = <Button fullWidth size="md" loading />
  } else if (missingMe) {
    cardAction = (
      <Stack gap={4}>
        <Button fullWidth size="md" variant="light" loading={meFetching} onClick={() => void refetchMe()}>
          내 정보 다시 불러오기
        </Button>
        <Text size="xs" c="dimmed" ta="center">
          내 정보를 불러오지 못해서 지원·관리 버튼을 보여 줄 수 없어요.
        </Text>
      </Stack>
    )
  } else if (isLeader) {
    cardAction = <LeaderActions project={project} />
  } else if (isMember) {
    cardAction = (
      <Button fullWidth size="md" disabled>
        이미 이 팀의 팀원이에요
      </Button>
    )
  } else {
    // 비로그인이면 me가 없다. 그때는 로그인 버튼이 먼저 보이므로 기술 검사를 하지 않는다
    cardAction = <ApplyButton project={project} hasSkills={me === undefined || me.skills.length > 0} />
  }

  return (
    <Stack gap="lg">
      <Anchor component={Link} to="/" size="sm" c="dimmed">
        ← 프로젝트 목록
      </Anchor>

      <Stack gap="xs">
        <Group gap={6}>
          <Badge color={STATUS_COLORS[project.status]} variant="light">
            {STATUS_LABELS[project.status]}
          </Badge>
          {project.fields.map((field) => (
            <Badge key={field} color="gray" variant="light" tt="none">
              {FIELD_LABELS[field]}
            </Badge>
          ))}
        </Group>
        <Title order={2}>{project.title}</Title>
        <Text c="dimmed" size="sm">
          모집 마감 {shortDate(project.deadline)}
          {open && ` (${dDayLabel(project.deadline)})`} · 활동 {shortDate(project.startDate)} ~{' '}
          {shortDate(project.endDate)} · 주 {project.weeklyHours}시간
          {project.timeSlots.length > 0 && ` · ${project.timeSlots.map((slot) => TIME_SLOT_LABELS[slot]).join(', ')}`}
        </Text>
      </Stack>

      <Grid gap="xl">
        <Grid.Col span={8}>
          <Stack gap="xl">
            <Section title="소개">
              <Text style={{ whiteSpace: 'pre-wrap' }}>{project.description}</Text>
            </Section>

            <Section title="요구 기술">
              {project.skills.length > 0 ? (
                <Stack gap={6}>
                  <SkillBadges skills={project.skills} showLevel />
                  <Text size="xs" c="dimmed">
                    진한 배지는 필수, 연한 배지는 우대 기술이에요. Lv.은 기대하는 숙련도(1~4)예요.
                  </Text>
                </Stack>
              ) : (
                <Text c="dimmed" size="sm">
                  정해진 기술이 없어요.
                </Text>
              )}
            </Section>

            <Section title={`현재 팀 구성 (${project.members.length}명)`}>
              <MemberList members={project.members} />
            </Section>

            {/* 지원 전 질문 (12/19 사용자 테스트 반영). 내 정보를 다 불러온 로그인 사용자 중 팀장이 아니면 질문할 수 있다 */}
            <Section title="지원 전 질문">
              <ProjectQuestions
                projectId={project.id}
                canAsk={status === 'authenticated' && me !== undefined && !isLeader}
                isLeader={isLeader}
              />
            </Section>
          </Stack>
        </Grid.Col>

        <Grid.Col span={4}>
          <Stack gap="md" pos="sticky" top={80}>
            <Card withBorder radius="md" padding="lg">
              <Stack gap="md">
                <Text fw={700}>모집 현황</Text>
                <RoleStatus project={project} />
                {cardAction}
              </Stack>
            </Card>

            {/* C-9 내 매칭 미리보기: 로그인 사용자의 매칭 점수·기여도·이유 (features/my-match) */}
            <MyMatchCard projectId={project.id} />
          </Stack>
        </Grid.Col>
      </Grid>
    </Stack>
  )
}