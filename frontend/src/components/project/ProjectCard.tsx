import { Badge, Card, Divider, Group, Stack, Text } from '@mantine/core'
import { Link } from 'react-router'
import type { ProjectSummary } from '../../api/projects'
import { FIELD_LABELS, STATUS_COLORS, STATUS_LABELS } from '../../constants/labels'
import { dDayLabel, daysUntil, shortDate } from '../../lib/date'
import { RoleSlots } from './RoleSlots'
import { SkillBadges } from './SkillBadges'

/** 프로젝트 목록의 카드 한 장. 카드 전체가 상세 화면 링크. */
export function ProjectCard({ project }: { project: ProjectSummary }) {
  const recruiting = project.status === 'RECRUITING' && daysUntil(project.deadline) >= 0

  return (
    <Card component={Link} to={`/projects/${project.id}`} withBorder radius="md" padding="lg" h="100%">
      <Stack gap="sm" h="100%">
        <Group justify="space-between" wrap="nowrap">
          <Group gap={6}>
            {project.boosted && (
              <Badge color="yellow" variant="filled">
                상단 노출
              </Badge>
            )}
            <Badge color={STATUS_COLORS[project.status]} variant="light">
              {STATUS_LABELS[project.status]}
            </Badge>
            {project.fields.map((field) => (
              <Badge key={field} color="gray" variant="light" tt="none">
                {FIELD_LABELS[field]}
              </Badge>
            ))}
          </Group>
          {recruiting && (
            <Text size="sm" fw={700} c={daysUntil(project.deadline) <= 3 ? 'red' : 'dimmed'}>
              {dDayLabel(project.deadline)}
            </Text>
          )}
        </Group>

        <Text fw={700} size="lg" lineClamp={2}>
          {project.title}
        </Text>

        <Text size="sm" c="dimmed">
          {shortDate(project.startDate)} ~ {shortDate(project.endDate)} · 주 {project.weeklyHours}시간
        </Text>

        <SkillBadges skills={project.skills} max={5} />

        {/* 남은 내용과 상관없이 모집 현황은 카드 아래쪽에 맞춘다 */}
        <Stack gap={6} mt="auto">
          <Divider />
          <Group justify="space-between" wrap="nowrap" align="flex-start">
            <RoleSlots roles={project.roles} />
            <Text size="sm" fw={600} c={project.totalRemaining > 0 ? 'teal' : 'dimmed'} style={{ whiteSpace: 'nowrap' }}>
              {project.totalRemaining > 0 ? `${project.totalRemaining}자리 남음` : '자리 없음'}
            </Text>
          </Group>
        </Stack>
      </Stack>
    </Card>
  )
}
