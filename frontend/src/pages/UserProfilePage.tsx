import {Anchor, Badge, Button, Center, Group, Stack, Text, Title, Tooltip} from '@mantine/core'
import {useQuery} from '@tanstack/react-query'
import type {ReactNode} from 'react'
import {Link, useLocation, useParams} from 'react-router'
import {fetchUserProfile, type Profile} from '../api/profile'
import {useSession} from '../auth/useSession'
import {PageLoader} from '../components/PageLoader'
import {FIELD_LABELS, ROLE_LABELS, TIME_SLOT_LABELS} from '../constants/labels'
import {LEVEL_LABELS} from '../constants/levels'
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

/** 프로필 본문: 기본 정보 → 기술 → 관심 분야 → 가능 시간 */
function ProfileView({profile}: { profile: Profile }) {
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
                {profile.githubUrl?.startsWith('https://') && (
                    <Anchor href={profile.githubUrl} target="_blank" rel="noopener noreferrer" size="sm">
                        GitHub
                    </Anchor>
                )}
            </Stack>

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

    return <ProfileView profile={profile}/>
}