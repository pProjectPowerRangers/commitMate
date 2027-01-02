import { Button, Group, Modal, Stack, Text, TextInput } from '@mantine/core'
import { notifications } from '@mantine/notifications'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { addLinkCategory, deleteLinkCategory, renameLinkCategory, type LinkCategory } from '../../api/workspaces'

/** 카테고리 만들기·이름 바꾸기. category가 있으면 이름 바꾸기 */
export function CategoryNameModal({
  projectId,
  category,
  onClose,
}: {
  projectId: number
  category: LinkCategory | null
  onClose: () => void
}) {
  const queryClient = useQueryClient()
  const [name, setName] = useState(category?.name ?? '')
  const save = useMutation({
    mutationFn: () =>
      category ? renameLinkCategory(projectId, category.id, name.trim()) : addLinkCategory(projectId, name.trim()),
    onSuccess: (saved) => {
      notifications.show({
        color: 'teal',
        message: category ? `이름을 "${saved.name}"(으)로 바꿨어요` : `"${saved.name}" 카테고리를 만들었어요`,
      })
      onClose()
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['workspaces'] }),
  })

  function submit(event: FormEvent) {
    event.preventDefault()
    if (name.trim()) save.mutate()
  }

  return (
    <Modal opened onClose={onClose} title={category ? '카테고리 이름 바꾸기' : '카테고리 만들기'} size="sm" centered>
      <form onSubmit={submit}>
        <Stack gap="md">
          <TextInput
            label="이름"
            placeholder="예: 개발, 발표 자료"
            value={name}
            maxLength={20}
            data-autofocus
            onChange={(event) => setName(event.currentTarget.value)}
          />
          <Group justify="flex-end">
            <Button variant="default" onClick={onClose} disabled={save.isPending}>
              닫기
            </Button>
            <Button type="submit" disabled={!name.trim()} loading={save.isPending}>
              {category ? '저장' : '만들기'}
            </Button>
          </Group>
        </Stack>
      </form>
    </Modal>
  )
}

/** 카테고리 삭제 확인. 안의 링크는 미분류로 옮겨진다 */
export function DeleteCategoryModal({
  projectId,
  category,
  linkCount,
  onClose,
}: {
  projectId: number
  category: LinkCategory
  linkCount: number
  onClose: () => void
}) {
  const queryClient = useQueryClient()
  const remove = useMutation({
    mutationFn: () => deleteLinkCategory(projectId, category.id),
    onSuccess: () => {
      notifications.show({ color: 'gray', message: `"${category.name}" 카테고리를 삭제했어요` })
      onClose()
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['workspaces'] }),
  })

  return (
    <Modal opened onClose={onClose} title="카테고리 삭제" size="sm" centered>
      <Stack gap="md">
        <Text>
          <b>{category.name}</b> 카테고리를 삭제할까요?
        </Text>
        {linkCount > 0 && (
          <Text size="sm" c="dimmed">
            안에 있는 링크 {linkCount}개는 지워지지 않고 미분류로 옮겨져요.
          </Text>
        )}
        <Group justify="flex-end">
          <Button variant="default" onClick={onClose} disabled={remove.isPending}>
            닫기
          </Button>
          <Button color="red" loading={remove.isPending} onClick={() => remove.mutate()}>
            삭제
          </Button>
        </Group>
      </Stack>
    </Modal>
  )
}
