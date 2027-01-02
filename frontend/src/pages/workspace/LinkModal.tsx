import { Button, Group, Modal, Select, Stack, TextInput } from '@mantine/core'
import { notifications } from '@mantine/notifications'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { addLink, addLinkCategory, editLink, type LinkCategory, type WorkspaceLink } from '../../api/workspaces'
import { normalizeUrl, suggestTitle, TITLE_EXAMPLES } from '../../lib/link'

const UNCATEGORIZED = 'none'
const NEW = 'new'

/** 링크 추가·수정 창. link가 있으면 수정. 저장한 링크를 onSaved로 알려 준다 */
export function LinkModal({
  projectId,
  categories,
  link,
  onSaved,
  onClose,
}: {
  projectId: number
  categories: LinkCategory[]
  link: WorkspaceLink | null
  onSaved: (link: WorkspaceLink) => void
  onClose: () => void
}) {
  const queryClient = useQueryClient()
  const [title, setTitle] = useState(link?.title ?? '')
  const [url, setUrl] = useState(link?.url ?? '')
  // 추가할 때는 직접 고르게 비워 둔다. 만든 카테고리가 없으면 고를 게 없으니 미분류
  const [category, setCategory] = useState<string | null>(() => {
    if (link) return link.categoryId === null ? UNCATEGORIZED : String(link.categoryId)
    return categories.length === 0 ? UNCATEGORIZED : null
  })
  const [newName, setNewName] = useState('')
  const [touched, setTouched] = useState(false)

  const save = useMutation({
    mutationFn: async () => {
      let categoryId = category === UNCATEGORIZED ? null : Number(category)
      if (category === NEW) {
        const created = await addLinkCategory(projectId, newName.trim())
        await queryClient.invalidateQueries({ queryKey: ['workspaces'] })
        // 아래 링크 저장이 실패해 다시 눌러도 카테고리를 또 만들지 않게 만든 것을 골라 둔다
        setCategory(String(created.id))
        categoryId = created.id
      }
      const request = { title: title.trim(), url: normalizeUrl(url), categoryId }
      return link ? editLink(projectId, link.id, request) : addLink(projectId, request)
    },
    onSuccess: (saved) => {
      notifications.show({ color: 'teal', message: `"${saved.title}" 링크를 ${link ? '수정했어요' : '추가했어요'}` })
      onSaved(saved)
      onClose()
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['workspaces'] }),
  })

  const titleError = touched && !title.trim() ? '제목을 적어 주세요' : null
  const urlError = touched && !url.trim() ? '주소를 붙여 넣어 주세요' : null
  const categoryError = touched && !category ? '카테고리를 골라 주세요' : null
  const nameError = touched && !newName.trim() ? '카테고리 이름을 적어 주세요' : null

  function submit(event: FormEvent) {
    event.preventDefault()
    setTouched(true)
    if (!title.trim() || !url.trim() || !category || (category === NEW && !newName.trim())) return
    save.mutate()
  }

  return (
    <Modal opened onClose={onClose} title={link ? '링크 수정' : '링크 추가'} centered>
      <form onSubmit={submit}>
        <Stack gap="md">
          <TextInput
            label="주소"
            placeholder="https://github.com/우리팀/저장소"
            value={url}
            error={urlError}
            maxLength={500}
            data-autofocus
            onChange={(event) => setUrl(event.currentTarget.value)}
            onBlur={() => {
              if (!title.trim()) setTitle(suggestTitle(url))
            }}
          />
          <Stack gap={6}>
            <TextInput
              label="제목"
              placeholder="예: 우리 저장소, CommitMate 저장소"
              value={title}
              error={titleError}
              maxLength={50}
              onChange={(event) => setTitle(event.currentTarget.value)}
            />
            <Group gap={6}>
              {TITLE_EXAMPLES.map((example) => (
                <Button key={example} size="compact-xs" variant="light" color="gray" onClick={() => setTitle(example)}>
                  {example}
                </Button>
              ))}
            </Group>
          </Stack>
          <Select
            label="카테고리"
            placeholder="카테고리를 골라 주세요"
            value={category}
            error={categoryError}
            allowDeselect={false}
            data={[
              ...categories.map((c) => ({ value: String(c.id), label: c.name })),
              { value: UNCATEGORIZED, label: '미분류' },
              { value: NEW, label: '+ 새 카테고리 만들기' },
            ]}
            onChange={setCategory}
          />
          {category === NEW && (
            <TextInput
              label="새 카테고리 이름"
              placeholder="예: 발표 자료"
              value={newName}
              error={nameError}
              maxLength={20}
              autoFocus
              onChange={(event) => setNewName(event.currentTarget.value)}
            />
          )}
          <Group justify="flex-end">
            <Button variant="default" onClick={onClose} disabled={save.isPending}>
              닫기
            </Button>
            <Button type="submit" loading={save.isPending}>
              {link ? '저장' : '추가'}
            </Button>
          </Group>
        </Stack>
      </form>
    </Modal>
  )
}
