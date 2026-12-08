// 지원자 목록 카드 한 장: 닉네임·역할·지원일, 매칭 점수, 기여도, 기술 요약 태그, 배지, 승인·거절.
// 카드를 누르면 상세(ApplicantDetailDrawer)가 열린다.
import { Badge, Card, Group, Stack, Text, Tooltip } from '@mantine/core'
import { ROLE_LABELS } from '../../../constants/labels'
import { BADGE_LABEL, STATUS_BADGE, formatAppliedAt } from '../labels'
import type { ApplicantListItem } from '../types'
import { DecisionButtons } from './DecisionButtons'

type Props = {
  projectId: number
  item: ApplicantListItem
  onOpen: (applicationId: number) => void
}

/** 큰 숫자 하나 + 작은 제목 (매칭 점수·기여도) */
function Metric({ label, value, hint }: { label: string; value: string; hint: string }) {
  return (
    <Tooltip label={hint} withArrow multiline w={220}>
      <Stack gap={0} align="center" miw={64}>
        <Text fw={700} size="xl" lh={1.1}>
          {value}
        </Text>
        <Text size="xs" c="dimmed">
          {label}
        </Text>
      </Stack>
    </Tooltip>
  )
}

export function ApplicantCard({ projectId, item, onOpen }: Props) {
  const status = STATUS_BADGE[item.status]
  const { summary } = item

  return (
    <Card withBorder radius="md" padding="md" style={{ cursor: 'pointer' }} onClick={() => onOpen(item.applicationId)}>
      <Group justify="space-between" align="flex-start" wrap="nowrap">
        <Stack gap={6} style={{ flex: 1, minWidth: 0 }}>
          <Group gap="xs">
            <Text fw={600}>{item.applicant.nickname}</Text>
            <Badge variant="light">{ROLE_LABELS[item.role.code]}</Badge>
            {item.status !== 'PENDING' && (
              <Badge variant="outline" color={status.color}>
                {status.label}
              </Badge>
            )}
            {item.badges.map((badge) => (
              <Badge key={badge} variant="light" color={badge === 'ROLE_FULL' ? 'orange' : 'gray'}>
                {BADGE_LABEL[badge]}
              </Badge>
            ))}
          </Group>

          {/* 기술 요약: 필수 보유(팀을 채우면 굵게) · 시간대 · 필수 미보유 */}
          <Group gap={6}>
            {summary.requiredHave.map((skill) => (
              <Badge key={skill.name} size="sm" tt="none" color="blue" variant={skill.fills ? 'filled' : 'light'}>
                {skill.name}
              </Badge>
            ))}
            {summary.slotMatch && (
              <Badge size="sm" color="teal" variant="light">
                시간대 일치
              </Badge>
            )}
            {summary.requiredMissing.map((name) => (
              <Badge key={name} size="sm" tt="none" color="gray" variant="outline" td="line-through">
                {name}
              </Badge>
            ))}
          </Group>

          <Text size="xs" c="dimmed">
            {formatAppliedAt(item.appliedAt)} 지원
          </Text>
        </Stack>

        <Group gap="md" wrap="nowrap" align="center">
          <Metric
            label="매칭"
            value={String(item.matchScore)}
            hint="기술·관심 분야·시간대를 합친 점수 (0~100)"
          />
          <Metric
            label="기여도"
            value={item.contribution === null ? '–' : `+${item.contribution}`}
            hint={
              item.contribution === null
                ? '팀이 요구 기술을 모두 채웠거나 이미 처리된 지원이라 기여도가 없어요'
                : '이 사람이 합류하면 팀의 부족한 기술이 얼마나 채워지는지 (0~100)'
            }
          />
          {item.status === 'PENDING' && (
            <DecisionButtons
              projectId={projectId}
              applicationId={item.applicationId}
              nickname={item.applicant.nickname}
              roleName={ROLE_LABELS[item.role.code]}
            />
          )}
        </Group>
      </Group>
    </Card>
  )
}
