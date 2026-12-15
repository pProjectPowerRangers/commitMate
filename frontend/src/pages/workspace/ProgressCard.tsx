import { ActionIcon, Button, Card, Group, Modal, Select, Stack, Stepper, Text, TextInput, Title } from '@mantine/core'
import { notifications } from '@mantine/notifications'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { updateProgress, type Progress, type Workspace } from '../../api/workspaces'
import { DEFAULT_STAGES, MAX_STAGES, MIN_STAGES, STAGE_NAME_MAX } from '../../constants/progress'

/** 단계 하나를 지운 뒤의 지금 단계 번호: 앞쪽이 지워지면 한 칸 당기고, 범위를 넘으면 마지막 단계로 */
function indexAfterRemove(current: number, removed: number, newLength: number) {
  const shifted = removed < current ? current - 1 : current
  return Math.min(shifted, newLength - 1)
}

/** 팀장용: 단계 이름 바꾸기·추가·삭제와 지금 단계 고르기. 저장을 눌러야 서버에 반영된다 */
function EditProgressModal({
                             projectId,
                             progress,
                             onClose,
                           }: {
  projectId: number
  progress: Progress
  onClose: () => void
}) {
  const queryClient = useQueryClient()
  const [stages, setStages] = useState<string[]>(progress.stages)
  const [current, setCurrent] = useState(progress.currentIndex)
  const [touched, setTouched] = useState(false)

  const save = useMutation({
    mutationFn: () => updateProgress(projectId, { stages: stages.map((name) => name.trim()), currentIndex: current }),
    onSuccess: () => {
      notifications.show({ color: 'teal', message: '진행 단계를 저장했어요' })
      onClose()
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['workspaces'] }),
  })

  function rename(index: number, name: string) {
    setStages(stages.map((old, i) => (i === index ? name : old)))
  }

  function remove(index: number) {
    const next = stages.filter((_, i) => i !== index)
    setStages(next)
    setCurrent(indexAfterRemove(current, index, next.length))
  }

  // 입력칸만 기본 6단계로 채운다. 저장을 눌러야 적용된다 (실수로 눌러도 닫기로 되돌릴 수 있게)
  function resetToDefault() {
    setStages(DEFAULT_STAGES)
    setCurrent(0)
    setTouched(false)
  }

  function submit(event: FormEvent) {
    event.preventDefault()
    setTouched(true)
    if (stages.some((name) => !name.trim())) return
    save.mutate()
  }

  return (
    <Modal opened onClose={onClose} title="진행 단계 수정" centered size="lg">
      <form onSubmit={submit}>
        <Stack gap="md">
          <Text size="sm" c="dimmed">
            단계는 {MIN_STAGES}~{MAX_STAGES}개, 이름은 {STAGE_NAME_MAX}자까지예요. 저장해야 팀원에게 보여요.
          </Text>

          <Stack gap="xs">
            {stages.map((name, index) => (
              <Group key={index} gap="xs" wrap="nowrap" align="flex-start">
                <Text w={24} ta="right" c="dimmed" size="sm" pt={6}>
                  {index + 1}
                </Text>
                <TextInput
                  style={{ flex: 1 }}
                  value={name}
                  maxLength={STAGE_NAME_MAX}
                  placeholder="단계 이름"
                  error={touched && !name.trim() ? '이름을 적어 주세요' : null}
                  onChange={(event) => rename(index, event.currentTarget.value)}
                />
                <ActionIcon
                  variant="subtle"
                  color="gray"
                  mt={4}
                  aria-label={`${index + 1}번 단계 삭제`}
                  disabled={stages.length <= MIN_STAGES}
                  onClick={() => remove(index)}
                >
                  ✕
                </ActionIcon>
              </Group>
            ))}
          </Stack>

          <Group gap="xs">
            <Button
              variant="light"
              size="xs"
              disabled={stages.length >= MAX_STAGES}
              onClick={() => setStages([...stages, ''])}
            >
              + 단계 추가
            </Button>
            <Button variant="default" size="xs" onClick={resetToDefault}>
              기본 단계로
            </Button>
          </Group>

          <Select
            label="지금 단계"
            data={stages.map((name, index) => ({
              value: String(index),
              label: `${index + 1}. ${name.trim() || '(이름 없음)'}`,
            }))}
            value={String(current)}
            allowDeselect={false}
            onChange={(value) => {
              if (value !== null) setCurrent(Number(value))
            }}
          />

          <Group justify="flex-end">
            <Button variant="default" onClick={onClose} disabled={save.isPending}>
              닫기
            </Button>
            <Button type="submit" loading={save.isPending}>
              저장
            </Button>
          </Group>
        </Stack>
      </form>
    </Modal>
  )
}

/** 협업 공간 맨 위: 프로젝트 진행 단계 (F14). 팀장은 단계를 눌러 바로 옮기거나 목록을 수정한다. 팀원은 보기만 */
export function ProgressCard({ workspace }: { workspace: Workspace }) {
  const queryClient = useQueryClient()
  const [editing, setEditing] = useState(false)
  const { project, progress, leader } = workspace
  const { stages, currentIndex } = progress

  const move = useMutation({
    mutationFn: (index: number) => updateProgress(project.id, { stages, currentIndex: index }),
    onSuccess: (saved) =>
      notifications.show({ color: 'teal', message: `"${saved.stages[saved.currentIndex]}" 단계로 옮겼어요` }),
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['workspaces'] }),
  })

  return (
    <Card withBorder radius="md" padding="lg">
      <Stack gap="md">
        <Group justify="space-between" align="flex-start">
          <div>
            <Title order={4}>진행 단계</Title>
            <Text size="sm" c="dimmed">
              지금 <b>{stages[currentIndex]}</b> 단계예요 ({currentIndex + 1}/{stages.length})
              {leader && ' · 단계를 누르면 그 단계로 옮겨요'}
            </Text>
          </div>
          {leader && (
            <Button variant="default" size="xs" onClick={() => setEditing(true)}>
              단계 수정
            </Button>
          )}
        </Group>

        {/* onStepClick이 없으면(팀원, 저장 중) 단계를 눌러도 아무 일도 없다 */}
        <Stepper
          active={currentIndex}
          size="sm"
          onStepClick={leader && !move.isPending ? (index) => move.mutate(index) : undefined}
        >
          {stages.map((name, index) => (
            <Stepper.Step key={index} label={name} />
          ))}
        </Stepper>
      </Stack>

      {editing && <EditProgressModal projectId={project.id} progress={progress} onClose={() => setEditing(false)} />}
    </Card>
  )
}