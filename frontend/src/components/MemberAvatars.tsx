import { Avatar, Tooltip } from '@mantine/core'
import { shortName } from '../lib/schedule'

const COLORS = ['blue', 'teal', 'orange', 'violet', 'pink', 'cyan', 'grape', 'lime']

/** 팀원 순서(팀장 먼저)로 색을 정한다. 같은 팀 안에서는 어느 화면에서나 같은 색 */
function memberColor(index: number) {
  return COLORS[index % COLORS.length]
}

/** 팀원 동그라미 묶음 (이름 두 글자) */
export function MemberAvatars({ members, size = 34 }: { members: { userId: number; name: string }[]; size?: number }) {
  return (
    <Avatar.Group spacing={size / 4}>
      {members.map((member, index) => (
        <Tooltip key={member.userId} label={member.name} withArrow>
          <Avatar size={size} radius="xl" color={memberColor(index)} variant="filled" fz={size * 0.36}>
            {shortName(member.name)}
          </Avatar>
        </Tooltip>
      ))}
    </Avatar.Group>
  )
}
