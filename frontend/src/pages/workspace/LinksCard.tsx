import {
  ActionIcon,
  Anchor,
  Badge,
  Box,
  Button,
  Card,
  Collapse,
  Group,
  Menu,
  Stack,
  Text,
  Title,
  Tooltip,
  UnstyledButton,
} from '@mantine/core'
import { useLocalStorage } from '@mantine/hooks'
import { notifications } from '@mantine/notifications'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { deleteLink, type LinkCategory, type WorkspaceLink } from '../../api/workspaces'
import { displayUrl, linkBadge } from '../../lib/link'
import { CategoryNameModal, DeleteCategoryModal } from './LinkCategoryModals'
import { LinkModal } from './LinkModal'

function LinkRow({ projectId, link, onEdit }: { projectId: number; link: WorkspaceLink; onEdit: () => void }) {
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
          <Tooltip label="링크 수정" withArrow>
            <ActionIcon variant="subtle" color="gray" aria-label={`${link.title} 링크 수정`} onClick={onEdit}>
              ✎
            </ActionIcon>
          </Tooltip>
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

/** 카테고리 하나: 제목을 누르면 안의 링크가 접히고 펼쳐진다. category가 null이면 미분류 (이름을 바꾸거나 지울 수 없다) */
function CategorySection({
  projectId,
  category,
  links,
  opened,
  onToggle,
  onRename,
  onDelete,
  onEditLink,
}: {
  projectId: number
  category: LinkCategory | null
  links: WorkspaceLink[]
  opened: boolean
  onToggle: () => void
  onRename: () => void
  onDelete: () => void
  onEditLink: (link: WorkspaceLink) => void
}) {
  const name = category?.name ?? '미분류'
  return (
    <div>
      <Group justify="space-between" wrap="nowrap">
        <UnstyledButton onClick={onToggle} aria-expanded={opened} py={6} style={{ flex: 1, minWidth: 0 }}>
          <Group gap="xs" wrap="nowrap">
            <Text c="dimmed" w={14} style={{ flexShrink: 0 }}>
              {opened ? '▾' : '▸'}
            </Text>
            <Text fw={700} c={category ? undefined : 'dimmed'} truncate>
              {name}
            </Text>
            <Badge variant="light" color="gray" tt="none" style={{ flexShrink: 0 }}>
              {links.length}
            </Badge>
          </Group>
        </UnstyledButton>
        {category && (
          <Menu position="bottom-end" withArrow>
            <Menu.Target>
              <ActionIcon variant="subtle" color="gray" aria-label={`${name} 카테고리 메뉴`}>
                ⋯
              </ActionIcon>
            </Menu.Target>
            <Menu.Dropdown>
              <Menu.Item onClick={onRename}>이름 바꾸기</Menu.Item>
              <Menu.Item color="red" onClick={onDelete}>
                삭제
              </Menu.Item>
            </Menu.Dropdown>
          </Menu>
        )}
      </Group>
      <Collapse expanded={opened}>
        <Stack gap="sm" pt={6}>
          {links.map((link) => (
            <LinkRow key={link.id} projectId={projectId} link={link} onEdit={() => onEditLink(link)} />
          ))}
          {links.length === 0 && (
            <Text size="sm" c="dimmed" pl={24}>
              아직 링크가 없어요
            </Text>
          )}
        </Stack>
      </Collapse>
    </div>
  )
}

/** 지금 열린 창 */
type Dialog =
  | { type: 'link'; link: WorkspaceLink | null }
  | { type: 'name'; category: LinkCategory | null }
  | { type: 'delete'; category: LinkCategory }

/** 접은 카테고리 목록에서 미분류를 가리키는 번호 (서버 번호는 1부터) */
const UNCATEGORIZED = 0

export function LinksCard({
  projectId,
  links,
  categories,
}: {
  projectId: number
  links: WorkspaceLink[]
  categories: LinkCategory[]
}) {
  const [dialog, setDialog] = useState<Dialog | null>(null)
  // 접은 카테고리 번호. 이 브라우저에만 기억한다 (팀원 화면에는 영향 없음)
  const [collapsed, setCollapsed] = useLocalStorage<number[]>({
    key: `commitmate.links.collapsed.${projectId}`,
    defaultValue: [],
    getInitialValueInEffect: false,
  })
  const toggle = (id: number) =>
    setCollapsed((prev) => (prev.includes(id) ? prev.filter((other) => other !== id) : [...prev, id]))
  const close = () => setDialog(null)

  // 방금 다른 팀원이 지운 카테고리의 링크도 빠지지 않게, 모르는 번호는 미분류로 본다
  const known = new Set(categories.map((c) => c.id))
  const linksOf = (id: number) => links.filter((l) => l.categoryId === id)
  const uncategorized = links.filter((l) => l.categoryId === null || !known.has(l.categoryId))

  return (
    <Card withBorder radius="md" padding="lg" h="100%">
      <Stack gap="md" h="100%">
        <Group justify="space-between" align="flex-start">
          <div>
            <Title order={4}>링크 모음</Title>
            <Text size="sm" c="dimmed">
              팀원 누구나 추가·수정·삭제할 수 있어요
            </Text>
          </div>
          <Group gap="xs">
            <Button variant="default" size="xs" onClick={() => setDialog({ type: 'name', category: null })}>
              + 카테고리
            </Button>
            <Button variant="default" size="xs" onClick={() => setDialog({ type: 'link', link: null })}>
              + 링크 추가
            </Button>
          </Group>
        </Group>

        {links.length === 0 && categories.length === 0 && (
          <Card withBorder radius="md" padding="lg" style={{ borderStyle: 'dashed' }}>
            <Stack gap={4} align="center">
              <Text fw={600}>아직 링크가 없어요</Text>
              <Text size="sm" c="dimmed">
                GitHub 저장소, Discord, Figma처럼 팀이 자주 여는 주소를 모아 두세요.
              </Text>
              <Anchor component="button" size="sm" onClick={() => setDialog({ type: 'link', link: null })}>
                첫 링크 추가하기
              </Anchor>
            </Stack>
          </Card>
        )}

        {categories.map((category) => (
          <CategorySection
            key={category.id}
            projectId={projectId}
            category={category}
            links={linksOf(category.id)}
            opened={!collapsed.includes(category.id)}
            onToggle={() => toggle(category.id)}
            onRename={() => setDialog({ type: 'name', category })}
            onDelete={() => setDialog({ type: 'delete', category })}
            onEditLink={(link) => setDialog({ type: 'link', link })}
          />
        ))}
        {uncategorized.length > 0 && (
          <CategorySection
            projectId={projectId}
            category={null}
            links={uncategorized}
            opened={!collapsed.includes(UNCATEGORIZED)}
            onToggle={() => toggle(UNCATEGORIZED)}
            onRename={close}
            onDelete={close}
            onEditLink={(link) => setDialog({ type: 'link', link })}
          />
        )}
      </Stack>

      {dialog?.type === 'link' && (
        <LinkModal
          projectId={projectId}
          categories={categories}
          link={dialog.link}
          // 접어 둔 카테고리에 넣었으면 펼쳐서 방금 저장한 링크가 보이게
          onSaved={(link) => setCollapsed((prev) => prev.filter((id) => id !== (link.categoryId ?? UNCATEGORIZED)))}
          onClose={close}
        />
      )}
      {dialog?.type === 'name' && (
        <CategoryNameModal projectId={projectId} category={dialog.category} onClose={close} />
      )}
      {dialog?.type === 'delete' && (
        <DeleteCategoryModal
          projectId={projectId}
          category={dialog.category}
          linkCount={linksOf(dialog.category.id).length}
          onClose={close}
        />
      )}
    </Card>
  )
}
