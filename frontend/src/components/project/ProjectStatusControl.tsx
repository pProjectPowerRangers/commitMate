// 프로젝트 관리 화면 머리말의 상태 표시 + 다음 단계 버튼 (B-6 상태 변경 API, B-8 완료 → 팀원 평가).
// 모집 중 → "모집 마감하기", 모집 마감 → "프로젝트 시작하기", 진행 중 → "프로젝트 완료하기", 완료 → "팀원 평가하기".
// 상태는 되돌릴 수 없어서 바꾸기 전에 확인 창을 한 번 띄운다.
import { Badge, Button, Group, Modal, Stack, Text } from '@mantine/core'
import { useDisclosure } from '@mantine/hooks'
import { notifications } from '@mantine/notifications'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Link } from 'react-router'
import { changeProjectStatus, fetchProject, type ProjectStatus } from '../../api/projects'
import { STATUS_COLORS, STATUS_LABELS } from '../../constants/labels'

type NextStep = {
  target: Exclude<ProjectStatus, 'RECRUITING'>
  label: string
  confirm: string
}

const NEXT: Partial<Record<ProjectStatus, NextStep>> = {
  RECRUITING: {
    target: 'CLOSED',
    label: '모집 마감',
    confirm: '모집을 마감하면 검토 중인 지원서는 모두 거절돼요. 다시 모집 중으로 되돌릴 수 없어요.',
  },
  CLOSED: {
    target: 'IN_PROGRESS',
    label: '프로젝트 시작',
    confirm: '프로젝트를 진행 중으로 바꿔요. 되돌릴 수 없어요.',
  },
  IN_PROGRESS: {
    target: 'COMPLETED',
    label: '프로젝트 완료',
    confirm: '완료하면 팀원 모두 협업 온도가 0.2℃ 올라가고, 14일 동안 서로 평가할 수 있어요. 되돌릴 수 없어요.',
  },
}

export function ProjectStatusControl({ projectId }: { projectId: number }) {
  const [opened, { open, close }] = useDisclosure(false)
  const queryClient = useQueryClient()
  const { data: project } = useQuery({
    queryKey: ['projects', projectId],
    queryFn: ({ signal }) => fetchProject(projectId, signal),
  })

  const next = project ? NEXT[project.status] : undefined
  const change = useMutation({
    mutationFn: (target: NextStep['target']) => changeProjectStatus(projectId, target),
    onSuccess: (result) => {
      close()
      notifications.show({
        color: 'teal',
        title: `${STATUS_LABELS[result.status]}(으)로 바꿨어요`,
        message:
          result.status === 'COMPLETED'
            ? '이제 팀원을 평가할 수 있어요.'
            : result.autoRejectedCount > 0
              ? `검토 중이던 지원서 ${result.autoRejectedCount}개를 거절했어요.`
              : project?.title,
      })
    },
    onError: close,
    // 지원자 목록·밸런스·마이페이지도 상태에 따라 바뀌어서 같이 다시 부른다
    onSettled: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: ['projects', projectId] }),
        queryClient.invalidateQueries({ queryKey: ['applicants', projectId] }),
        queryClient.invalidateQueries({ queryKey: ['me'] }),
      ]),
  })

  if (!project) return null

  return (
    <Group gap="sm" wrap="nowrap" style={{ flexShrink: 0 }}>
      <Badge color={STATUS_COLORS[project.status]} variant="light" size="lg">
        {STATUS_LABELS[project.status]}
      </Badge>
      {next && (
        // 옆의 상태 배지와 헷갈리지 않게 테두리 버튼 + "~하기"로 쓴다
        <Button size="sm" variant="outline" onClick={open}>
          {next.label}하기
        </Button>
      )}
      {project.status === 'COMPLETED' && (
        <Button size="xs" component={Link} to={`/projects/${projectId}/reviews`}>
          팀원 평가하기
        </Button>
      )}

      {next && (
        <Modal opened={opened} onClose={close} title={`${next.label}할까요?`} centered>
          <Stack gap="md">
            <Text size="sm">{next.confirm}</Text>
            <Group justify="flex-end">
              <Button variant="default" onClick={close} disabled={change.isPending}>
                그대로 두기
              </Button>
              <Button loading={change.isPending} onClick={() => change.mutate(next.target)}>
                {next.label}
              </Button>
            </Group>
          </Stack>
        </Modal>
      )}
    </Group>
  )
}
