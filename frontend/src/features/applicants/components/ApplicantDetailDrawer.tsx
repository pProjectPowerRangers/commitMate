// 지원자 상세 (오른쪽 서랍): 동기, 점수 내역, 커버리지 전→후, 기술별 3색 막대, 그 밖의 보유 기술, 추천 이유 전부.
import { Alert, Badge, Divider, Drawer, Group, List, Loader, Stack, Text } from '@mantine/core'
import type { ReactNode } from 'react'
import { formatTemperature } from '../../../lib/temperature'
import { ROLE_LABELS } from '../../../constants/labels'
import { EFFECT_STYLE, STATUS_BADGE, formatAppliedAt } from '../labels'
import { useApplicantDetail } from '../queries'
import { DecisionButtons } from './DecisionButtons'
import { SkillCompareRow } from './SkillCompareRow'

type Props = {
  projectId: number
  /** 열린 지원서 번호. null이면 닫힘 */
  applicationId: number | null
  onClose: () => void
}

function Section({ title, children }: { title: string; children: ReactNode }) {
  return (
    <Stack gap="xs">
      <Text size="sm" fw={700}>
        {title}
      </Text>
      {children}
    </Stack>
  )
}

export function ApplicantDetailDrawer({ projectId, applicationId, onClose }: Props) {
  const { data, isPending, isError, error } = useApplicantDetail(projectId, applicationId)

  return (
    <Drawer opened={applicationId !== null} onClose={onClose} position="right" size="md" title="지원자 상세">
      {isPending && <Loader size="sm" />}
      {isError && (
        <Alert color="red" title="상세를 불러오지 못했어요">
          {error.message}
        </Alert>
      )}
      {data && (
        <Stack gap="lg">
          <Group justify="space-between" align="flex-start">
            <Stack gap={4}>
              <Group gap="xs">
                <Text fw={700} size="lg">
                  {data.applicant.nickname}
                </Text>
                <Badge variant="outline" color={STATUS_BADGE[data.status].color}>
                  {STATUS_BADGE[data.status].label}
                </Badge>
              </Group>
              <Text size="sm" c="dimmed">
                {ROLE_LABELS[data.role.code]} 지원 · 남은 자리 {data.role.remaining} · {formatAppliedAt(data.appliedAt)}
                {data.applicant.temperature !== null && ` · 협업 온도 ${formatTemperature(data.applicant.temperature)}`}
              </Text>
            </Stack>
            {data.status === 'PENDING' && (
              <DecisionButtons
                projectId={projectId}
                applicationId={data.applicationId}
                nickname={data.applicant.nickname}
                roleName={ROLE_LABELS[data.role.code]}
                onDone={onClose}
              />
            )}
          </Group>

          <Section title="지원 동기">
            <Text size="sm" style={{ whiteSpace: 'pre-wrap' }}>
              {data.motivation}
            </Text>
          </Section>

          <Section title={`매칭 점수 ${data.matchScore}`}>
            <Group gap="lg">
              <Text size="sm">기술 {data.scores.skill}</Text>
              <Text size="sm">관심 분야 {data.scores.interest}</Text>
              <Text size="sm">시간대 {data.scores.availability}</Text>
            </Group>
          </Section>

          {data.coverage && (
            <Section title="합류하면 팀 커버리지">
              <Text size="sm">
                {data.coverage.before} → <b>{data.coverage.after}</b>
                {data.contribution !== null && (
                  <Text span c="blue" fw={600} ml={8}>
                    기여도 +{data.contribution}
                  </Text>
                )}
              </Text>
            </Section>
          )}

          <Section title="요구 기술 비교">
            {/* 3색 범례: 막대 색이 무슨 뜻인지 */}
            <Group gap="md">
              <Text size="xs" c="dimmed">
                윗줄 팀 최고 · 아랫줄 지원자
              </Text>
              {Object.values(EFFECT_STYLE).map((style) => (
                <Text key={style.label} size="xs" fw={600} c={style.color}>
                  ■ {style.label}
                </Text>
              ))}
            </Group>
            {data.skills.map((skill) => (
              <SkillCompareRow key={skill.skillId} skill={skill} />
            ))}
          </Section>

          {data.extraSkills.length > 0 && (
            <Section title="그 밖의 보유 기술 (점수 미반영)">
              <Group gap={6}>
                {data.extraSkills.map((skill) => (
                  <Badge key={skill.skillId} tt="none" variant="light" color="gray">
                    {skill.name} Lv.{skill.level}
                  </Badge>
                ))}
              </Group>
            </Section>
          )}

          {data.reasons.length > 0 && (
            <Section title="추천 이유">
              <List size="sm" spacing={4}>
                {data.reasons.map((reason) => (
                  <List.Item key={reason}>{reason}</List.Item>
                ))}
              </List>
            </Section>
          )}

          <Divider />
          <Text size="xs" c="dimmed">
            점수는 참고용이며 실력 평가가 아닙니다.
          </Text>
        </Stack>
      )}
    </Drawer>
  )
}
