// 지원하기 모달: 역할 선택 + 지원 동기(500자) → POST /api/projects/{projectId}/applications
// 프로젝트 상세 화면(B-3)의 "지원하기" 버튼이 연다. 역할 목록은 상세 응답(project.roles)을 그대로 받고,
// 화면 글자는 B-3과 같은 ROLE_LABELS(constants/labels.ts)로 바꾼다.
//
// 에러는 lib/queryClient.ts 공통 정책이 서버 message로 토스트를 띄운다. 자주 나오는 것:
//   APPLY_005 이미 지원함 · APPLY_006 거절된 프로젝트 · APPLY_003 모집 마감 · APPLY_012 보유 기술 0개 · APPLY_002 내 프로젝트
//   (비로그인 401은 공통 정책이 /login으로 보낸다)
import { Button, Group, Modal, Select, Stack, Text, Textarea } from '@mantine/core'
import { notifications } from '@mantine/notifications'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import type { RoleSummary, SkillCategory } from '../../api/projects'
import { ROLE_LABELS } from '../../constants/labels'
import { applyToProject } from './api'

/** 서버와 같은 기준: 이모지도 1자로 센다 (백엔드 Application.validateMotivation이 codePoint로 셈) */
const MOTIVATION_MAX = 500
const countChars = (text: string) => [...text].length   // // [...text] = 진짜 글자 단위로 쪼갬 → 이모지도 1자 but .length는 이모지를 2자로 셈

type Props = {
  opened: boolean
  onClose: () => void
  projectId: number
  /** 프로젝트 상세의 역할별 정원 (remaining 0이면 고를 수 없게 표시) */
  roles: RoleSummary[]
}

export function ApplyModal({ opened, onClose, projectId, roles }: Props) {
  const queryClient = useQueryClient()
  const [role, setRole] = useState<SkillCategory | null>(null)
  const [motivation, setMotivation] = useState('')

  const length = countChars(motivation)
  const tooLong = length > MOTIVATION_MAX
  const canSubmit = role !== null && motivation.trim().length > 0 && !tooLong

  const apply = useMutation({
    mutationFn: () => applyToProject(projectId, { role: role!, motivation: motivation.trim() }),
    onSuccess: () => {    // 성공 토스트 → 입력칸 비우기 → 창 닫기 → ['projects', projectId] 무효화로 상세의 "남은 자리"를 새로고침
      notifications.show({ color: 'teal', title: '지원했어요', message: '팀장이 확인하면 결과를 알려 드릴게요.' })
      setRole(null)
      setMotivation('')
      onClose()
      // 프로젝트 상세(B-3)를 다시 불러온다. 키는 ProjectDetailPage와 같게
      void queryClient.invalidateQueries({ queryKey: ['projects', projectId] })
      // 내 지원 내역도 다시 불러온다. 상세의 버튼이 "지원함 · 검토 중"으로 바로 바뀌고 마이페이지에도 보인다
      void queryClient.invalidateQueries({ queryKey: ['me', 'applications'] })
    },
  })

  return (
    <Modal opened={opened} onClose={() => !apply.isPending && onClose()} title="프로젝트 지원하기" centered>
      <Stack gap="md">
        <Select
          label="지원할 역할"
          placeholder="역할을 골라 주세요"
          required
          value={role}
          onChange={(value) => setRole(value as SkillCategory | null)}
          data={roles.map((r) => ({
            value: r.role,
            label: r.remaining > 0 ? `${ROLE_LABELS[r.role]} (${r.remaining}자리 남음)` : `${ROLE_LABELS[r.role]} (마감)`,
            disabled: r.remaining <= 0,   // 마감된 역할은 목록에 회색으로 보이지만 고를 수 없음
          }))}
        />
        <Textarea
          label="지원 동기"
          placeholder="해 본 것, 해 보고 싶은 것, 참여 가능한 시간 등을 적어 주세요"
          required
          autosize
          minRows={4}
          maxRows={10}
          value={motivation}
          onChange={(e) => setMotivation(e.currentTarget.value)}
          error={tooLong ? `${MOTIVATION_MAX}자 이내로 적어 주세요` : undefined}
        />
        <Text size="xs" c={tooLong ? 'red' : 'dimmed'} ta="right" mt={-10}>
          {length} / {MOTIVATION_MAX}
        </Text>
        <Group justify="flex-end">
          <Button variant="default" onClick={onClose} disabled={apply.isPending}>
            취소
          </Button>
          <Button onClick={() => apply.mutate()} disabled={!canSubmit} loading={apply.isPending}>
            지원하기
          </Button>
        </Group>
      </Stack>
    </Modal>
  )
}
