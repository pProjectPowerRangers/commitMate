// 지원자 상세 (오른쪽 서랍): 동기, 점수 내역, 커버리지 전→후, 기술별 3색 막대, 그 밖의 보유 기술, 추천 이유 전부.
import { Alert, Anchor, Badge, Divider, Drawer, Group, List, Loader, Stack, Text } from '@mantine/core'
import type { ReactNode } from 'react'
import { formatTemperature } from '../../../lib/temperature'
import { COLLAB_GOAL_LABELS, MEETING_STYLE_LABELS, ROLE_LABELS } from '../../../constants/labels'
import { EFFECT_STYLE, STATUS_BADGE, formatAppliedAt } from '../labels'
import { useApplicantAiReason, useApplicantDetail } from '../queries'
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
  // AI 설명은 검토 중(coverage 있음)일 때만 부른다. 승인·거절된 지원서는 서버도 null을 주므로 요청 자체를 아낀다
  const aiTarget = data?.coverage ? applicationId : null
  const aiReason = useApplicantAiReason(projectId, aiTarget)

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
                {data.applicant.reviewCount !== null && ` (평가 ${data.applicant.reviewCount}건)`}  {/* 평가 수를 같이 보여 줘야 36.5℃가 기본값인지 알 수 있다 */}
              </Text>
            </Stack>
            {data.status === 'PENDING' && (
              <DecisionButtons
                projectId={projectId}
                applicationId={data.applicationId}
                nickname={data.applicant.nickname}
                roleName={ROLE_LABELS[data.role.code]}
                roleFull={data.role.remaining <= 0}   // 남은 자리 0이면 승인 버튼 끔
                onDone={onClose}
              />
            )}
          </Group>

          {/* 작업 이력·협업 방식 (12/19 사용자 테스트 반영). 점수엔 안 넣고 팀장이 참고만 한다 */}
          <Section title="작업 이력·협업 방식">
            <Stack gap={4}>
              <Text size="sm">
                주당 가능 시간: {data.applicant.weeklyHours === null ? '미입력' : `${data.applicant.weeklyHours}시간`}
              </Text>
              <Text size="sm">
                목표: {data.applicant.collabGoal ? COLLAB_GOAL_LABELS[data.applicant.collabGoal] : '미입력'}
                {' · '}회의: {data.applicant.meetingStyle ? MEETING_STYLE_LABELS[data.applicant.meetingStyle] : '미입력'}
              </Text>
              <Group gap="md">
                {/* 사용자가 적은 주소라서 https:// 로 시작할 때만 링크로 만든다 (프로필 화면과 같은 기준) */}
                {data.applicant.githubUrl?.startsWith('https://') && (
                  <Anchor href={data.applicant.githubUrl} target="_blank" rel="noopener noreferrer" size="sm">
                    GitHub
                  </Anchor>
                )}
                {data.applicant.portfolioUrl?.startsWith('https://') && (
                  <Anchor href={data.applicant.portfolioUrl} target="_blank" rel="noopener noreferrer" size="sm">
                    포트폴리오
                  </Anchor>
                )}
                {!data.applicant.githubUrl && !data.applicant.portfolioUrl && (
                  <Text size="sm" c="dimmed">등록한 링크가 없어요</Text>
                )}
              </Group>
            </Stack>
          </Section>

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

          {/* AI 설명: 만드는 중이면 작은 로더, 문장이 오면 표시, null(꺼짐·실패)이면 아무것도 안 보임 → 아래 규칙 이유만 */}
          {aiTarget !== null && (aiReason.isPending || aiReason.data?.text) && (
            <Section title="AI 설명">
              {aiReason.isPending ? (
                <Group gap="xs">
                  <Loader size="xs" />
                  <Text size="sm" c="dimmed">
                    계산 근거로 설명을 만드는 중이에요
                  </Text>
                </Group>
              ) : (
                <Alert color="indigo" variant="light" p="sm">
                  <Text size="sm">{aiReason.data?.text}</Text>
                  <Text size="xs" c="dimmed" mt={4}>
                    AI가 위 점수의 근거만 보고 쓴 문장이에요. 점수는 바꾸지 않아요.
                  </Text>
                </Alert>
              )}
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
            기여도는 우리 팀 빈칸을 채우는 정도이며 실력 점수가 아닙니다.
          </Text>
        </Stack>
      )}
    </Drawer>
  )
}
