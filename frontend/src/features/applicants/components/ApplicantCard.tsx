// 지원자 목록 카드 한 장: 닉네임·역할·지원일, 매칭 점수, 기여도, 기술 요약 태그, 배지, 승인·거절.
// 카드를 누르면 상세(ApplicantDetailDrawer)가 열린다.
import { Badge, Card, Group, Stack, Text, Tooltip } from '@mantine/core'
import { TemperatureBadge } from '../../../components/review/TemperatureMeter'
import { ROLE_LABELS } from '../../../constants/labels'
import { BADGE_LABEL, STATUS_BADGE, formatAppliedAt } from '../labels'
import type { ApplicantListItem } from '../types'
import { DecisionButtons } from './DecisionButtons'

type Props = {  // 이 컴포넌트가 부모에게서 받는 값의 목록
  projectId: number
  item: ApplicantListItem
  onOpen: (applicationId: number) => void   // "번호 하나를 받고 아무것도 돌려주지 않는 함수"를 받는다는 뜻.
}

/** 큰 숫자 하나 + 작은 제목 (매칭 점수·기여도) */
function Metric({ label, value, hint }: { label: string; value: string; hint: string }) {
  // 큰 숫자 47 + 아래 작은 "매칭" 글자, 마우스를 올리면 설명(Tooltip)이 나와요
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
  // 추천 이유 한 줄: 이 사람이 팀에 없거나 레벨이 모자란 필수 기술을 채우면(fills) 그 기술 이름을 모아 문장으로 만든다.
  // 상세 서랍을 열어야만 이유가 보여서, 카드에서도 바로 보이게 했다 (사용자 테스트 반영)
  const filled = summary.requiredHave.filter((skill) => skill.fills).map((skill) => skill.name)
  const reason = filled.length > 0 ? `팀에 부족한 ${filled.join(', ')} 기술을 채워요` : null

  return (
    <Card withBorder radius="md" padding="md" style={{ cursor: 'pointer' }} onClick={() => onOpen(item.applicationId)}> {/*카드 아무 데나 누르면 → 부모가 준 onOpen에 지원서 번호를 넘김*/}
      <Group justify="space-between" align="flex-start" wrap="nowrap">
        <Stack gap={6} style={{ flex: 1, minWidth: 0 }}>
          <Group gap="xs">
            <Text fw={600}>{item.applicant.nickname}</Text>
            <Badge variant="light">{ROLE_LABELS[item.role.code]}</Badge>  {/* 서버가 준 "FRONTEND"를 표에서 찾아 "프론트엔드"로 바꿈 */}
            {item.applicant.temperature !== null && <TemperatureBadge value={item.applicant.temperature} reviewCount={item.applicant.reviewCount} />}  {/* 협업 온도(B-8). 점수엔 안 넣고 표시만 */}
            {item.status !== 'PENDING' && (   // 검토 중이 아니면 "승인"/"거절" 테두리 배지를 보여줌.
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

          {reason && (   // 채우는 기술이 없으면 이 줄은 안 보인다
            <Text size="sm" fw={600} c="teal.8">
              추천 이유: {reason}
            </Text>
          )}

          {/* 기술 요약: 필수 보유(팀을 채우면 굵게) · 시간대 · 필수 미보유 */}
          <Group gap={6}>
            {summary.requiredHave.map((skill) => (    // 팀에 부족한 걸 채워 주면 진한 파랑, 이미 팀이 충분하면 연한 파랑
              <Badge key={skill.name} size="sm" tt="none" color="blue" variant={skill.fills ? 'filled' : 'light'}>
                {skill.name}
              </Badge>
            ))}
            {item.applicant.weeklyHours !== null && (   // 주당 가능 시간 (사용자 테스트 반영)
              <Badge size="sm" color="gray" variant="light">
                주 {item.applicant.weeklyHours}시간
              </Badge>
            )}
            {summary.slotMatch && (   // 시간대가 하나라도 겹치면 "시간대 일치" 초록 태그
              <Badge size="sm" color="teal" variant="light">
                시간대 일치
              </Badge>
            )}
            {summary.requiredMissing.map((name) => (    // 회색에 취소선(td="line-through"). 필수인데 부족한 기술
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
              roleFull={item.badges.includes('ROLE_FULL')}   // 카드에 "정원 초과" 배지가 붙은 지원자는 승인 못 함
            />
          )}
        </Group>
      </Group>
    </Card>
  )
}
