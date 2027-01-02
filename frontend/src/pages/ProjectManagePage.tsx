import { Badge, Group, Stack, Tabs, Text, Title } from '@mantine/core'
import { useQuery } from '@tanstack/react-query'
import { useParams, useSearchParams } from 'react-router'
import { IS_BALANCE_MOCK } from '../api/balance'
import { fetchProject } from '../api/projects'
import { ProjectStatusControl } from '../components/project/ProjectStatusControl'
import { ApplicantsTab } from '../features/applicants/components/ApplicantsTab'
import { BoostCard } from '../features/payment/BoostCard'
import { TeamBalanceTab } from './manage/TeamBalanceTab'
import NotFoundPage from './NotFoundPage'

const TABS = ['applicants', 'balance'] as const
type ManageTab = (typeof TABS)[number]

function toTab(value: string | null): ManageTab {
  return TABS.includes(value as ManageTab) ? (value as ManageTab) : 'applicants'
}

/** 프로젝트 관리 — 지원자 탭(서연, C-5) / 팀 밸런스 탭(우주, D-4) (?tab=applicants|balance, 팀장 전용, 로그인 필요) */
export default function ProjectManagePage() {
  const params = useParams()
  const projectId = Number(params.projectId)
  const [searchParams, setSearchParams] = useSearchParams()
  const tab = toTab(searchParams.get('tab'))

  const validId = Number.isInteger(projectId) && projectId > 0
  // 제목에 쓸 공고 이름. 상세·상태 버튼과 같은 키라서 요청은 한 번만 나간다
  const { data: project } = useQuery({
    queryKey: ['projects', projectId],
    queryFn: ({ signal }) => fetchProject(projectId, signal),
    enabled: validId,
  })

  if (!validId) return <NotFoundPage />

  // 탭만 바꾸고 나머지 주소 값(개발용 balanceMock 등)은 유지한다
  const changeTab = (value: string | null) =>
    setSearchParams(
      (prev) => {
        const next = new URLSearchParams(prev)
        next.set('tab', toTab(value))
        return next
      },
      { replace: true },
    )

  return (
    <Stack gap="md">
      <Group justify="space-between" align="center" wrap="nowrap">
        <div style={{ minWidth: 0 }}>
          <Text size="sm" c="dimmed">
            프로젝트 관리
          </Text>
          {/* 불러오는 동안에도 줄 높이를 지켜서 화면이 밀리지 않게 한다 */}
          <Title order={2} lineClamp={2}>
            {project?.title ?? '\u00A0'}
          </Title>
        </div>
        {/* 상태 변경(마감·시작·완료)과 완료 뒤 팀원 평가 입구 (B-6·B-8) */}
        <ProjectStatusControl projectId={projectId} />
      </Group>
      <BoostCard projectId={projectId} />

      {/* keepMounted=false: 보고 있는 탭의 데이터만 불러온다 */}
      <Tabs value={tab} onChange={changeTab} keepMounted={false}>
        <Tabs.List>
          <Tabs.Tab value="applicants">지원자</Tabs.Tab>
          <Tabs.Tab value="balance">팀 밸런스</Tabs.Tab>
        </Tabs.List>
        <Tabs.Panel value="applicants" pt="md">
          <ApplicantsTab projectId={projectId} />
        </Tabs.Panel>
        <Tabs.Panel value="balance" pt="md">
          <TeamBalanceTab projectId={projectId} onReviewApplicants={() => changeTab('applicants')} />
        </Tabs.Panel>
      </Tabs>
      {import.meta.env.DEV && IS_BALANCE_MOCK && tab === 'balance' && (
        <Group gap={6}>
          <Badge size="xs" variant="outline" color="gray">
            개발
          </Badge>
          <Text size="xs" c="dimmed">
            예시 바꿔 보기: 주소에 &balanceMock=partial | all-covered | no-skills | forbidden | error
          </Text>
        </Group>
      )}
    </Stack>
  )
}
