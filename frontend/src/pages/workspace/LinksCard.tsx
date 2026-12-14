import { ActionIcon, Anchor, Box, Button, Card, Group, Modal, Stack, Text, TextInput, Title, Tooltip } from '@mantine/core'
import { useDisclosure } from '@mantine/hooks'
import { notifications } from '@mantine/notifications'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useState, type FormEvent, type ReactNode } from 'react'
import { addLink, deleteLink, type WorkspaceLink } from '../../api/workspaces'

/** 주소로 아이콘 글자·색을 고른다. 모르는 주소면 제목 앞 두 글자 */
function linkBadge(link: { title: string; url: string }) {
  const host = hostOf(link.url)
  if (host.includes('github')) return { label: 'GH', color: '#1f2328' }
  if (host.includes('discord')) return { label: 'DC', color: '#5865f2' }
  if (host.includes('figma')) return { label: 'Fi', color: '#f24e1e' }
  if (host.includes('notion')) return { label: 'N', color: '#4b5563' }
  if (host.includes('slack')) return { label: 'SL', color: '#4a154b' }
  if (host.includes('google')) return { label: 'G', color: '#1a73e8' }
  return { label: link.title.trim().slice(0, 2).toUpperCase() || '🔗', color: '#228be6' }
}

function hostOf(url: string) {
  try {
    return new URL(url).hostname.toLowerCase()
  } catch {
    return ''
  }
}

/** 화면 표시용: https:// 와 끝의 / 를 뗀다 */
function displayUrl(url: string) {
  return url.replace(/^https?:\/\//i, '').replace(/\/$/, '')
}

/** http(s)가 없으면 https://를 붙인다 */
function normalizeUrl(value: string) {
  const url = value.trim()
  return /^https?:\/\//i.test(url) ? url : `https://${url}`
}

/** 주소를 붙여 넣었는데 제목이 비어 있으면 채워 줄 제목 */
function suggestTitle(url: string) {
  const host = hostOf(normalizeUrl(url))
  if (host.includes('github')) return 'GitHub 저장소'
  if (host.includes('discord')) return 'Discord 채널'
  if (host.includes('figma')) return 'Figma 화면 설계'
  if (host.includes('notion')) return '회의록 (Notion)'
  return ''
}

const TITLE_EXAMPLES = ['GitHub 저장소', 'Discord 채널', 'Figma 화면 설계', '회의록 (Notion)']

function AddLinkModal({ projectId, opened, onClose }: { projectId: number; opened: boolean; onClose: () => void }) {
  const queryClient = useQueryClient()
  const [title, setTitle] = useState('')
  const [url, setUrl] = useState('')
  const [touched, setTouched] = useState(false)

  const add = useMutation({
    mutationFn: () => addLink(projectId, { title: title.trim(), url: normalizeUrl(url) }),
    onSuccess: (link) => {
      notifications.show({ color: 'teal', message: `"${link.title}" 링크를 추가했어요` })
      close()
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['workspaces'] }),
  })

  function close() {
    setTitle('')
    setUrl('')
    setTouched(false)
    onClose()
  }

  const titleError = touched && !title.trim() ? '제목을 적어 주세요' : null
  const urlError = touched && !url.trim() ? '주소를 붙여 넣어 주세요' : null

  function submit(event: FormEvent) {
    event.preventDefault()
    setTouched(true)
    if (!title.trim() || !url.trim()) return
    add.mutate()
  }

  return (
    <Modal opened={opened} onClose={close} title="링크 추가" centered>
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
          <Group justify="flex-end">
            <Button variant="default" onClick={close} disabled={add.isPending}>
              닫기
            </Button>
            <Button type="submit" loading={add.isPending}>
              추가
            </Button>
          </Group>
        </Stack>
      </form>
    </Modal>
  )
}

function LinkRow({ projectId, link }: { projectId: number; link: WorkspaceLink }) {
  const queryClient = useQueryClient()
  const badge = linkBadge(link)
  const remove = useMutation({
    mutationFn: () => deleteLink(projectId, link.id),
    onSuccess: () => notifications.show({ color: 'gray', message: `"${link.title}" 링크를 지웠어요` }),
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['workspaces'] }),
  })

  return (
    <Card withBorder radius="md" padding="sm">
      <Group wrap="nowrap" gap="md">
        <Box
          w={44}
          h={44}
          style={{ borderRadius: 10, background: badge.color, flexShrink: 0, display: 'grid', placeItems: 'center' }}
        >
          <Text c="white" fw={700} size="sm">
            {badge.label}
          </Text>
        </Box>
        <Stack gap={0} style={{ minWidth: 0, flex: 1 }}>
          <Text fw={700} truncate>
            {link.title}
          </Text>
          <Text size="sm" c="dimmed" truncate>
            {displayUrl(link.url)}
          </Text>
        </Stack>
        <Group gap={4} wrap="nowrap">
          <Button component="a" href={link.url} target="_blank" rel="noopener noreferrer" variant="default" size="xs">
            열기 ↗
          </Button>
          <Tooltip label="링크 지우기" withArrow>
            <ActionIcon
              variant="subtle"
              color="gray"
              aria-label={`${link.title} 링크 지우기`}
              loading={remove.isPending}
              onClick={() => remove.mutate()}
            >
              ✕
            </ActionIcon>
          </Tooltip>
        </Group>
      </Group>
    </Card>
  )
}

export function LinksCard({ projectId, links, footer }: { projectId: number; links: WorkspaceLink[]; footer: ReactNode }) {
  const [opened, { open, close }] = useDisclosure(false)

  return (
    <Card withBorder radius="md" padding="lg" h="100%">
      <Stack gap="md" h="100%">
        <Group justify="space-between" align="flex-start">
          <div>
            <Title order={4}>링크 모음</Title>
            <Text size="sm" c="dimmed">
              팀원 누구나 추가·삭제할 수 있어요
            </Text>
          </div>
          <Button variant="default" size="xs" onClick={open}>
            + 링크 추가
          </Button>
        </Group>

        {links.length === 0 ? (
          <Card withBorder radius="md" padding="lg" style={{ borderStyle: 'dashed' }}>
            <Stack gap={4} align="center">
              <Text fw={600}>아직 링크가 없어요</Text>
              <Text size="sm" c="dimmed">
                GitHub 저장소, Discord, Figma처럼 팀이 자주 여는 주소를 모아 두세요.
              </Text>
              <Anchor component="button" size="sm" onClick={open}>
                첫 링크 추가하기
              </Anchor>
            </Stack>
          </Card>
        ) : (
          <Stack gap="sm">
            {links.map((link) => (
              <LinkRow key={link.id} projectId={projectId} link={link} />
            ))}
          </Stack>
        )}

        <Box mt="auto">{footer}</Box>
      </Stack>
      <AddLinkModal projectId={projectId} opened={opened} onClose={close} />
    </Card>
  )
}
