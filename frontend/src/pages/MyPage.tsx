import {Anchor, Badge, Button, Card, Center, Group, Modal, SimpleGrid, Stack, Tabs, Text, Title} from '@mantine/core'
import {useDisclosure} from '@mantine/hooks'
import {notifications} from '@mantine/notifications'
import {useMutation, useQuery, useQueryClient, type UseQueryResult} from '@tanstack/react-query'
import type {ReactNode} from 'react'
import {Link} from 'react-router'
import {
  type ApplicationStatus,
  cancelApplication,
  fetchMyApplications,
  fetchMyProjects,
  fetchMyTeams,
  type MyApplication,
  type MyTeam,
} from '../api/me'
import type {ProjectStatus} from '../api/projects'
import {PageLoader} from '../components/PageLoader'
import {ProjectCard} from '../components/project/ProjectCard'
import {ROLE_LABELS, STATUS_COLORS, STATUS_LABELS} from '../constants/labels'
import {shortDate} from '../lib/date'

const APPLICATION_STATUS: Record<ApplicationStatus, { label: string; color: string }> = {
    PENDING: {label: '검토 중', color: 'blue'},
    APPROVED: {label: '승인', color: 'teal'},
    REJECTED: {label: '거절', color: 'red'},
    CANCELED: {label: '취소', color: 'gray'},
}

/**
 * 다른 계정(팀장)이 승인·거절하면 내 화면에도 바뀐 상태가 보여야 한다 (D-5 완료 기준).
 * 서버 푸시가 없으므로(WebSocket 범위 밖) 지원 내역·소속 팀은 30초마다 다시 부른다. 창으로 돌아올 때도 다시 부른다(기본 동작).
 * 30초는 인앱 알림의 읽지 않은 수 갱신 주기와 같은 값이다.
 */
const STATUS_REFRESH_MS = 30_000

/**
 * 검토 중인 지원서인데 모집이 끝난 경우의 안내. STATUS_LABELS를 그대로 넣으면
 * "모집이 진행 중 상태예요"(아직 모집 중으로 읽힘)처럼 어색해서 이 경우에만 쓰는 문구를 둔다.
 */
const CLOSED_HINT: Partial<Record<ProjectStatus, string>> = {
    CLOSED: '모집이 마감됐어요',
    IN_PROGRESS: '이미 프로젝트가 시작됐어요',
    COMPLETED: '종료된 프로젝트예요',
}

/** "2026-12-08T14:10:00+09:00" → "12.08" (서버 시각은 서울 기준이라 앞의 날짜를 그대로 쓴다) */
function dateOf(isoDateTime: string) {
    return shortDate(isoDateTime.slice(0, 10))
}

/** 조회 상태별 공통 화면: 로딩 → 실패(다시 시도) → 빈 목록 → 내용 */
function QueryState<T>({
                           query,
                           empty,
                           children,
                       }: {
    query: UseQueryResult<T[]>
    empty: ReactNode
    children: (items: T[]) => ReactNode
}) {
    if (query.isPending) return <PageLoader/>
    if (query.isError) {
        return (
            <Center h={200}>
                <Stack align="center" gap="xs">
                    <Text fw={600}>목록을 불러오지 못했어요</Text>
                    <Text c="dimmed" size="sm">
                        {query.error.message}
                    </Text>
                    <Button variant="light" loading={query.isFetching} onClick={() => void query.refetch()}>
                        다시 시도
                    </Button>
                </Stack>
            </Center>
        )
    }
    if (query.data.length === 0) {
        return (
            <Center h={200}>
                <Stack align="center" gap="xs">
                    {empty}
                </Stack>
            </Center>
        )
    }
    return <>{children(query.data)}</>
}

/**
 * 지원서 취소 (PR #81 리뷰 제안). 검토 중인 줄에만 버튼을 보이고, 확인 창을 한 번 거친다.
 * 취소해도 같은 프로젝트에 다시 지원할 수 있다 (CANCELED → PENDING 재지원).
 * 그사이 팀장이 먼저 승인·거절했으면 서버가 409(APPLY_008·APPLY_009)로 막고, 공통 에러 토스트가 서버 문구를 보여 준다.
 * 성공·실패 모두 지원 내역·소속 팀을 다시 불러와 실제 상태를 보여 준다.
 */
function CancelApplicationButton({item}: { item: MyApplication }) {
    const [opened, {open, close}] = useDisclosure(false)
    const queryClient = useQueryClient()
    const cancel = useMutation({
        mutationFn: () => cancelApplication(item.applicationId),
        onSuccess: () => {
            close()
            notifications.show({color: 'teal', title: '지원을 취소했어요', message: item.project.title})
        },
        onError: close,
        onSettled: () =>
            Promise.all([
                queryClient.invalidateQueries({queryKey: ['me']}),
                queryClient.invalidateQueries({queryKey: ['projects', item.project.id]}),
            ]),
    })

    return (
        <>
            <Button size="xs" variant="subtle" color="red" onClick={open}>
                지원 취소
            </Button>
            <Modal opened={opened} onClose={close} title="지원을 취소할까요?" centered>
                <Stack gap="md">
                    <Text size="sm">
                        <b>{item.project.title}</b>에 낸 {ROLE_LABELS[item.role]} 지원을 취소해요. 모집 중이면 나중에 다시 지원할 수 있어요.
                    </Text>
                    <Group justify="flex-end">
                        <Button variant="default" onClick={close} disabled={cancel.isPending}>
                            그대로 두기
                        </Button>
                        <Button color="red" loading={cancel.isPending} onClick={() => cancel.mutate()}>
                            지원 취소
                        </Button>
                    </Group>
                </Stack>
            </Modal>
        </>
    )
}

function ApplicationRow({item}: { item: MyApplication }) {
    const status = APPLICATION_STATUS[item.status]
    // 카드 전체를 링크로 두면 안에 넣은 취소 버튼이 링크 안의 버튼이 되므로, 제목만 링크로 둔다
    return (
        <Card withBorder radius="md" padding="md">
            <Group justify="space-between" wrap="nowrap">
                <Stack gap={4} style={{minWidth: 0}}>
                    <Anchor component={Link} to={`/projects/${item.project.id}`} fw={600} c="inherit" truncate>
                        {item.project.title}
                    </Anchor>
                    <Group gap={6}>
                        <Badge variant="light" color="gray" tt="none">
                            {ROLE_LABELS[item.role]}
                        </Badge>
                        <Text size="sm" c="dimmed">
                            {dateOf(item.appliedAt)} 지원
                        </Text>
                        {item.status === 'PENDING' && CLOSED_HINT[item.project.status] && (
                            <Text size="sm" c="dimmed">
                                · {CLOSED_HINT[item.project.status]}
                            </Text>
                        )}
                    </Group>
                </Stack>
                <Group gap="xs" wrap="nowrap">
                    {item.status === 'PENDING' && <CancelApplicationButton item={item}/>}
                    <Badge size="lg" color={status.color} variant={item.status === 'APPROVED' ? 'filled' : 'light'}>
                        {status.label}
                    </Badge>
                </Group>
            </Group>
        </Card>
    )
}

function TeamRow({team}: { team: MyTeam }) {
    return (
        <Card component={Link} to={`/projects/${team.project.id}`} withBorder radius="md" padding="md">
            <Group justify="space-between" wrap="nowrap">
                <Stack gap={4} style={{minWidth: 0}}>
                    <Group gap={6} wrap="nowrap">
                        <Text fw={600} truncate>
                            {team.project.title}
                        </Text>
                        {team.leader && (
                            <Badge size="sm" variant="light">
                                팀장
                            </Badge>
                        )}
                    </Group>
                    <Text size="sm" c="dimmed">
                        내 역할 {ROLE_LABELS[team.myRole]} · 팀원 {team.memberCount}명
                        · {shortDate(team.project.startDate)} ~{' '}
                        {shortDate(team.project.endDate)}
                    </Text>
                </Stack>
                <Badge color={STATUS_COLORS[team.project.status]} variant="light">
                    {STATUS_LABELS[team.project.status]}
                </Badge>
            </Group>
        </Card>
    )
}

/** 마이페이지 — 내 지원 내역, 소속 팀, 내가 만든 프로젝트 (로그인 필요, D-5) */
export default function MyPage() {
    const applications = useQuery({
        queryKey: ['me', 'applications'],
        queryFn: ({signal}) => fetchMyApplications(signal),
        refetchInterval: STATUS_REFRESH_MS,
        meta: {handlesError: true},
    })
    const teams = useQuery({
        queryKey: ['me', 'teams'],
        queryFn: ({signal}) => fetchMyTeams(signal),
        refetchInterval: STATUS_REFRESH_MS,
        meta: {handlesError: true},
    })
    const projects = useQuery({
        queryKey: ['me', 'projects'],
        queryFn: ({signal}) => fetchMyProjects(signal),
        meta: {handlesError: true},
    })

    const count = (query: UseQueryResult<unknown[]>) => (query.data ? ` ${query.data.length}` : '')

    return (
        <Stack gap="lg">
            <Group justify="space-between" align="flex-start">
                <div>
                    <Title order={2}>마이페이지</Title>
                    <Text c="dimmed" size="sm">
                        내 지원 상태와 소속 팀, 내가 만든 프로젝트를 한곳에서 확인해요.
                    </Text>
                </div>
                {/* 프로필 편집으로 가는 입구 (A-4). 가입 직후 말고는 들어갈 길이 없어서 여기에 둔다 */}
                <Button component={Link} to="/profile/edit" variant="light">
                    프로필 편집
                </Button>
            </Group>

            <Tabs defaultValue="applications" keepMounted={false}>
                <Tabs.List>
                    <Tabs.Tab value="applications">지원 내역{count(applications)}</Tabs.Tab>
                    <Tabs.Tab value="teams">소속 팀{count(teams)}</Tabs.Tab>
                    <Tabs.Tab value="projects">내가 만든 프로젝트{count(projects)}</Tabs.Tab>
                </Tabs.List>

                <Tabs.Panel value="applications" pt="md">
                    <QueryState
                        query={applications}
                        empty={
                            <>
                                <Text fw={600}>아직 지원한 프로젝트가 없어요</Text>
                                <Button component={Link} to="/" variant="light">
                                    프로젝트 찾기
                                </Button>
                            </>
                        }
                    >
                        {(items) => (
                            <Stack gap="sm">
                                {items.map((item) => (
                                    <ApplicationRow key={item.applicationId} item={item}/>
                                ))}
                            </Stack>
                        )}
                    </QueryState>
                </Tabs.Panel>

                <Tabs.Panel value="teams" pt="md">
                    <QueryState
                        query={teams}
                        empty={
                            <>
                                <Text fw={600}>아직 소속된 팀이 없어요</Text>
                                <Text c="dimmed" size="sm">
                                    지원이 승인되거나 프로젝트를 만들면 여기에 팀이 보여요.
                                </Text>
                            </>
                        }
                    >
                        {(items) => (
                            <Stack gap="sm">
                                {items.map((team) => (
                                    <TeamRow key={team.teamId} team={team}/>
                                ))}
                            </Stack>
                        )}
                    </QueryState>
                </Tabs.Panel>

                <Tabs.Panel value="projects" pt="md">
                    <QueryState
                        query={projects}
                        empty={
                            <>
                                <Text fw={600}>아직 만든 프로젝트가 없어요</Text>
                                <Button component={Link} to="/projects/new" variant="light">
                                    프로젝트 등록
                                </Button>
                            </>
                        }
                    >
                        {(items) => (
                            <SimpleGrid cols={{base: 1, sm: 2, lg: 3}}>
                                {items.map((project) => (
                                    <ProjectCard key={project.id} project={project}/>
                                ))}
                            </SimpleGrid>
                        )}
                    </QueryState>
                </Tabs.Panel>
            </Tabs>
        </Stack>
    )
}
