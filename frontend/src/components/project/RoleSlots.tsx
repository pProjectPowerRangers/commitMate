import { Badge, Group } from '@mantine/core'
import type { RoleSummary } from '../../api/projects'
import { ROLE_LABELS } from '../../constants/labels'

/** 역할별 남은 자리 배지 ("백엔드 1자리"). 다 찬 역할은 회색 "마감". */
export function RoleSlots({ roles }: { roles: RoleSummary[] }) {
  return (
    <Group gap={6}>
      {roles.map(({ role, remaining }) => (
        <Badge
          key={role}
          variant={remaining > 0 ? 'outline' : 'default'}
          color={remaining > 0 ? 'teal' : 'gray'}
          radius="sm"
          tt="none"
        >
          {ROLE_LABELS[role]} {remaining > 0 ? `${remaining}자리` : '마감'}
        </Badge>
      ))}
    </Group>
  )
}
