import { Box, Button, Stack } from '@mantine/core'
import { Link } from 'react-router'
import type { ProjectSummary } from '../../api/projects'
import { ProjectCard } from './ProjectCard'

/** 마이페이지 "내가 만든 프로젝트"의 카드. 공고 카드 아래에 관리 화면으로 바로 가는 버튼을 붙인다 */
export function MyProjectCard({ project }: { project: ProjectSummary }) {
  // 모집이 끝나면 지원자 검토보다 시작·완료 처리가 주된 일이라 이름을 바꾼다
  const label = project.status === 'RECRUITING' ? '지원자 관리' : '프로젝트 관리'

  return (
    <Stack gap="xs">
      {/* 카드가 남는 높이를 채워서, 한 줄에 놓인 카드들의 버튼 위치가 같아진다 */}
      <Box style={{ flex: 1 }}>
        <ProjectCard project={project} />
      </Box>
      <Button component={Link} to={`/projects/${project.id}/manage`} variant="light" fullWidth>
        {label}
      </Button>
    </Stack>
  )
}