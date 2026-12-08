import { Badge, Group, Paper, Stack, Text } from '@mantine/core'
import { Bar, BarChart, CartesianGrid, Tooltip, XAxis, YAxis, type BarShapeProps, type TooltipContentProps } from 'recharts'
import type { BalanceSkill, SkillStatus } from '../../api/balance'

/** 역량 막대 색. FULFILLED만 초록 (#50 합의) */
const STATUS_COLOR: Record<SkillStatus, string> = {
  FULFILLED: 'var(--mantine-color-teal-6)',
  PARTIAL: 'var(--mantine-color-orange-5)',
  MISSING: 'var(--mantine-color-red-6)',
}
const STATUS_LABEL: Record<SkillStatus, string> = { FULFILLED: '충족', PARTIAL: '레벨 부족', MISSING: '없음' }
const REQUIRED_LINE_COLOR = 'var(--mantine-color-dark-4)'
const TRACK_COLOR = 'var(--mantine-color-gray-1)'
const MAX_LEVEL = 4
const ROW_HEIGHT = 44

/**
 * 막대 하나: 길이 = 팀 최고 레벨(0~4), 요구 레벨 자리에 세로 점선.
 * 충족(FULFILLED)이면 초록으로 칠하고 선은 생략한다.
 * 요구 레벨 위치는 0~4 전체 길이인 배경(background) 막대를 기준으로 계산한다 (팀 레벨이 0이어도 선을 그릴 수 있게).
 */
function LevelBar(props: BarShapeProps) {
  const { x, y, width, height, background } = props
  const skill = props.payload as BalanceSkill
  const lineX =
    background?.x != null && background.width != null
      ? background.x + (background.width * skill.requiredLevel) / MAX_LEVEL
      : null

  return (
    <g>
      {width > 0 && <rect x={x} y={y} width={width} height={height} rx={3} fill={STATUS_COLOR[skill.status]} />}
      {skill.status !== 'FULFILLED' && lineX !== null && (
        <line
          x1={lineX}
          x2={lineX}
          y1={y - 5}
          y2={y + height + 5}
          stroke={REQUIRED_LINE_COLOR}
          strokeWidth={2}
          strokeDasharray="4 3"
        />
      )}
    </g>
  )
}

/** 세로축 기술 이름 + 필수/우대 */
function SkillTick({ x, y, payload, skills }: { x?: number | string; y?: number | string; payload?: { value: unknown }; skills: BalanceSkill[] }) {
  const skill = skills.find((s) => s.name === payload?.value)
  const required = skill?.importance === 'REQUIRED'
  return (
    <text x={x} y={y} dy={4} textAnchor="end" fontSize={13} fill="var(--mantine-color-text)">
      {String(payload?.value ?? '')}
      <tspan dx={6} fontSize={11} fill={required ? 'var(--mantine-color-red-7)' : 'var(--mantine-color-dimmed)'}>
        {required ? '필수' : '우대'}
      </tspan>
    </text>
  )
}

function SkillTooltip({ active, payload }: TooltipContentProps) {
  if (!active || !payload?.length) return null
  const skill = payload[0].payload as BalanceSkill
  return (
    <Paper withBorder shadow="sm" p="sm" maw={260}>
      <Stack gap={4}>
        <Group gap={6}>
          <Text fw={600} size="sm">
            {skill.name}
          </Text>
          <Badge size="xs" variant="light" color={skill.importance === 'REQUIRED' ? 'red' : 'gray'}>
            {skill.importance === 'REQUIRED' ? '필수' : '우대'}
          </Badge>
          <Badge size="xs" variant="light" color={skill.status === 'FULFILLED' ? 'teal' : skill.status === 'PARTIAL' ? 'orange' : 'red'}>
            {STATUS_LABEL[skill.status]}
          </Badge>
        </Group>
        <Text size="xs">
          팀 최고 레벨 {skill.teamMaxLevel} / 요구 레벨 {skill.requiredLevel}
        </Text>
        <Text size="xs" c="dimmed">
          {skill.coveredBy.length > 0
            ? `보유: ${skill.coveredBy.map((m) => `${m.nickname} Lv.${m.level}`).join(', ')}`
            : '이 기술을 가진 팀원이 없어요'}
        </Text>
      </Stack>
    </Paper>
  )
}

function LegendItem({ color, label, dashed }: { color: string; label: string; dashed?: boolean }) {
  return (
    <Group gap={6} wrap="nowrap">
      {dashed ? (
        <svg width="14" height="14" aria-hidden="true">
          <line x1="7" x2="7" y1="0" y2="14" stroke={color} strokeWidth="2" strokeDasharray="4 3" />
        </svg>
      ) : (
        <span style={{ width: 12, height: 12, borderRadius: 3, background: color, display: 'inline-block' }} />
      )}
      <Text size="xs" c="dimmed">
        {label}
      </Text>
    </Group>
  )
}

/** 기술별 역량 가로 막대 (Recharts). 순서는 서버가 정렬한 그대로 — 필수가 위 */
export function SkillLevelChart({ skills }: { skills: BalanceSkill[] }) {
  return (
    <Stack gap="xs">
      <Group gap="md">
        <LegendItem color={STATUS_COLOR.FULFILLED} label="충족" />
        <LegendItem color={STATUS_COLOR.PARTIAL} label="레벨 부족" />
        <LegendItem color={REQUIRED_LINE_COLOR} label="요구 레벨" dashed />
      </Group>
      <BarChart
        layout="vertical"
        data={skills}
        // responsive: 창 크기·확대 배율이 바뀌면 카드 너비를 다시 재서 그린다 (없으면 처음 크기에 고정)
        responsive
        width="100%"
        height={skills.length * ROW_HEIGHT + 40}
        margin={{ top: 8, right: 24, bottom: 8, left: 8 }}
        barCategoryGap="30%"
        accessibilityLayer
      >
        <CartesianGrid horizontal={false} strokeDasharray="3 3" />
        <XAxis
          type="number"
          domain={[0, MAX_LEVEL]}
          ticks={[0, 1, 2, 3, 4]}
          allowDecimals={false}
          tickFormatter={(level: number) => `Lv.${level}`}
          fontSize={12}
        />
        <YAxis
          type="category"
          dataKey="name"
          width={130}
          tickLine={false}
          axisLine={false}
          tick={(tickProps) => <SkillTick {...tickProps} skills={skills} />}
        />
        <Tooltip content={(tooltipProps) => <SkillTooltip {...tooltipProps} />} cursor={{ fill: 'var(--mantine-color-gray-0)' }} />
        <Bar dataKey="teamMaxLevel" background={{ fill: TRACK_COLOR }} shape={LevelBar} isAnimationActive={false} />
      </BarChart>
    </Stack>
  )
}
