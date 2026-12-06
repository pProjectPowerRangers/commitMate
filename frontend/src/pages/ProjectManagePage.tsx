import { Tabs, Text } from '@mantine/core'
import { useParams, useSearchParams } from 'react-router'
import { PagePlaceholder } from '../components/PagePlaceholder'

const TABS = ['applicants', 'balance'] as const
type ManageTab = (typeof TABS)[number]

function toTab(value: string | null): ManageTab {
  return TABS.includes(value as ManageTab) ? (value as ManageTab) : 'applicants'
}

/** 프로젝트 관리 — 지원자 탭 / 팀 밸런스 탭 (?tab=applicants|balance, 팀장 전용, 로그인 필요) */
export default function ProjectManagePage() {
  const { projectId } = useParams()
  const [searchParams, setSearchParams] = useSearchParams()
  const tab = toTab(searchParams.get('tab'))

  return (
    <PagePlaceholder title={`프로젝트 관리 (#${projectId})`} owner="서연">
      <Tabs value={tab} onChange={(value) => setSearchParams({ tab: toTab(value) }, { replace: true })}>
        <Tabs.List>
          <Tabs.Tab value="applicants">지원자</Tabs.Tab>
          <Tabs.Tab value="balance">팀 밸런스</Tabs.Tab>
        </Tabs.List>
        <Tabs.Panel value="applicants" pt="md">
          <Text size="sm">지원자 카드(매칭 점수·기여도·추천 이유·배지), 정렬, 승인·거절</Text>
        </Tabs.Panel>
        <Tabs.Panel value="balance" pt="md">
          <Text size="sm">커버리지 점수, 기술별 막대, 역할별 충원 현황, 부족 항목 제안</Text>
        </Tabs.Panel>
      </Tabs>
    </PagePlaceholder>
  )
}
