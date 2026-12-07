import { Tabs, Text, Title } from '@mantine/core'
import { useParams, useSearchParams } from 'react-router'
import { ApplicantsTab } from '../features/applicants/components/ApplicantsTab'
import NotFoundPage from './NotFoundPage'

const TABS = ['applicants', 'balance'] as const
type ManageTab = (typeof TABS)[number]

function toTab(value: string | null): ManageTab {
  return TABS.includes(value as ManageTab) ? (value as ManageTab) : 'applicants'
}

/** 프로젝트 관리 — 지원자 탭 / 팀 밸런스 탭 (?tab=applicants|balance, 팀장 전용, 로그인 필요) */
export default function ProjectManagePage() {
  const { projectId: rawId } = useParams()
  const projectId = Number(rawId)
  const [searchParams, setSearchParams] = useSearchParams()
  const tab = toTab(searchParams.get('tab'))

  // /projects/abc/manage 처럼 숫자가 아니면 없는 페이지
  if (!Number.isInteger(projectId) || projectId <= 0) return <NotFoundPage />

  return (
    <>
      <Title order={2} mb="md">
        프로젝트 관리
      </Title>
      <Tabs value={tab} onChange={(value) => setSearchParams({ tab: toTab(value) }, { replace: true })}>
        <Tabs.List>
          <Tabs.Tab value="applicants">지원자</Tabs.Tab>
          <Tabs.Tab value="balance">팀 밸런스</Tabs.Tab>
        </Tabs.List>
        <Tabs.Panel value="applicants" pt="md">
          <ApplicantsTab projectId={projectId} />
        </Tabs.Panel>
        <Tabs.Panel value="balance" pt="md">
          <Text size="sm" c="dimmed">
            커버리지 점수, 기술별 막대, 역할별 충원 현황, 부족 항목 제안 (준비 중)
          </Text>
        </Tabs.Panel>
      </Tabs>
    </>
  )
}
