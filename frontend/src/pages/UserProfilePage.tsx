import { Anchor, Badge, Button, Center, Group, Stack, Text, Title, Tooltip } from '@mantine/core'
import { useQuery } from '@tanstack/react-query'
import type { ReactNode } from 'react'
import { Link, useLocation, useParams } from 'react-router'
import { fetchMyProfile, fetchUserProfile, type Profile } from '../api/profile'
import { useSession } from '../auth/useSession'
import { PageLoader } from '../components/PageLoader'
import { CollabTemperatureSection } from '../components/review/CollabTemperatureSection'
import { ServerUnavailable } from '../components/ServerUnavailable'
import { COLLAB_GOAL_LABELS, FIELD_LABELS, MEETING_STYLE_LABELS, ROLE_LABELS, TIME_SLOT_LABELS } from '../constants/labels'
import { LEVEL_LABELS } from '../constants/levels'
import NotFoundPage from './NotFoundPage'

/** 제목 + 내용 묶음 */
function Section({title, children}: { title: string; children: ReactNode }) {
  return (
    <Stack gap="xs">
      <Title order={4}>{title}</Title>
      {children}
    </Stack>
  )
}

/** 비어 있는 칸에 보여 줄 회색 글자 */
function Empty({children}: { children: ReactNode }) {
  return (
    <Text c="dimmed" size="sm">
      {children}
    </Text>
  )
}

/** 프로필 본문: 기본 정보 → 협업 온도 → 기술 → 관심 분야 → 가능 시간 (내 프로필이면 맨 아래 마이페이지 이동 버튼) */
function ProfileView({profile, isMine}: { profile: Profile; isMine: boolean }) {
  const subtitle = [profile.major, profile.grade ? `${profile.grade}학년` : null].filter(Boolean).join(' · ')

  return (
    <Stack gap="lg">
      <Stack gap={4}>
        <Group gap="xs">
          <Title order={2}>{profile.name}</Title>
          {profile.preferredRole && <Badge variant="light">{ROLE_LABELS[profile.preferredRole]}</Badge>}
        </Group>
        {subtitle && (
          <Text c="dimmed" size="sm">
            {subtitle}
          </Text>
        )}
        {profile.intro && <Text>{profile.intro}</Text>}
        {/* 사용자가 입력한 주소라서 https:// 로 시작할 때만 링크로 만든다 (javascript: 같은 주소 차단) */}
        <Group gap="md">
          {profile.githubUrl?.startsWith('https://') && (
            <Anchor href={profile.githubUrl} target="_blank" rel="noopener noreferrer" size="sm">
              GitHub
            </Anchor>
          )}
          {/* 포트폴리오도 GitHub과 같은 이유로 https:// 일 때만 링크로 (사용자 테스트 반영) */}
          {profile.portfolioUrl?.startsWith('https://') && (
            <Anchor href={profile.portfolioUrl} target="_blank" rel="noopener noreferrer" size="sm">
              포트폴리오
            </Anchor>
          )}
        </Group>
      </Stack>

      <Section title="협업 온도">
        <CollabTemperatureSection userId={profile.userId}/>
      </Section>

      <Section title="기술">
        {profile.skills.length === 0 ? (
          <Empty>아직 등록한 기술이 없어요</Empty>
        ) : (
          <Group gap={6}>
            {profile.skills.map((skill) => (
              <Tooltip key={skill.skillId} label={LEVEL_LABELS[skill.level]}>
                <Badge variant="light" color="gray" tt="none" size="lg">
                  {skill.name} · Lv.{skill.level}
                </Badge>
              </Tooltip>
            ))}
          </Group>
        )}
      </Section>

      <Section title="관심 분야">
        {profile.interests.length === 0 ? (
          <Empty>아직 고른 관심 분야가 없어요</Empty>
        ) : (
          <Group gap={6}>
            {profile.interests.map((field) => (
              <Badge key={field} variant="light" color="gray" tt="none">
                {FIELD_LABELS[field]}
              </Badge>
            ))}
          </Group>
        )}
      </Section>

      <Section title="참여 가능 시간">
        {profile.weeklyHours === null ? (
          <Empty>아직 입력하지 않았어요</Empty>
        ) : (
          <Text size="sm">
            주 {profile.weeklyHours}시간
            {profile.timeSlots.length > 0 && ` · ${profile.timeSlots.map((slot) => TIME_SLOT_LABELS[slot]).join(', ')}`}
          </Text>
        )}
      </Section>

      {/* 협업 방식 (사용자 테스트 반영). 둘 다 비어 있으면 안내 문구 */}
      <Section title="협업 방식">
        {profile.collabGoal === null && profile.meetingStyle === null ? (
          <Empty>아직 입력하지 않았어요</Empty>
        ) : (
          <Text size="sm">
            {profile.collabGoal && `목표: ${COLLAB_GOAL_LABELS[profile.collabGoal]}`}
            {profile.collabGoal && profile.meetingStyle && ' · '}
            {profile.meetingStyle && `회의: ${MEETING_STYLE_LABELS[profile.meetingStyle]}`}
          </Text>
        )}
      </Section>

      {/* D-15: 마이페이지의 [내 프로필 보기 →]로 들어온 길을 되돌아가는 버튼. 남의 프로필에는 보이지 않는다 */}
      {isMine && (
        <Group justify="flex-end">
          <Button component={Link} to="/mypage" variant="light">
            마이페이지로 이동
          </Button>
        </Group>
      )}
    </Stack>
  )
}

/** 프로필 보기 (/users/:userId). 화면은 누구나 열 수 있지만 API는 로그인이 필요하다 */
export default function UserProfilePage() {
  const {userId: rawId} = useParams()
  const userId = Number(rawId)
  const validId = Number.isInteger(userId) && userId > 0
  const {status} = useSession()
  const location = useLocation()

  const {data: profile, isPending, isError, error, refetch, isFetching} = useQuery({
    queryKey: ['users', userId],
    queryFn: ({signal}) => fetchUserProfile(userId, signal),
    // 앱 시작 직후(checking)에 부르면 401이 날 수 있어서, 로그인이 확인된 뒤에만 부른다
    enabled: validId && status === 'authenticated',
    meta: {handlesError: true},
  })
  // 내 프로필인지 알려고 부른다 (세션에 userId가 없어서). 로그인·프로필 편집 화면과 같은 키라 대개 캐시에 있고,
  // 실패하면 버튼만 숨긴다. 잘못된 주소(404 화면)에서는 부를 필요가 없어서 validId도 본다
  const {data: me} = useQuery({
    queryKey: ['users', 'me'],
    queryFn: ({signal}) => fetchMyProfile(signal),
    enabled: validId && status === 'authenticated',
    meta: {handlesError: true},
  })

  if (!validId || error?.status === 404) return <NotFoundPage/>

  if (status === 'anonymous') {
    return (
      <Center h={240}>
        <Stack align="center" gap="xs">
          <Text fw={600}>로그인하면 프로필을 볼 수 있어요</Text>
          {/* state.from: 로그인 후 이 화면으로 돌아오게 (#85 LoginPage가 읽는 값) */}
          <Button component={Link} to="/login" state={{from: location}} variant="light">
            로그인
          </Button>
        </Stack>
      </Center>
    )
  }

  // 앱 시작 때 서버에 닿지 못하면(unavailable) 로그인 여부를 몰라 요청을 시작하지 않는다(enabled).
  // 그대로 두면 로딩이 끝나지 않으니, 로그인 필요한 화면(RequireAuth)과 같은 연결 안내를 보여 준다
  if (status === 'unavailable') return <ServerUnavailable/>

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

  return <ProfileView profile={profile} isMine={me?.userId === profile.userId}/>
}