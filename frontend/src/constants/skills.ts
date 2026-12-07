// TODO(GET /api/skills 생기면 삭제): 기술 목록 임시 하드코딩
//
// 지금은 서버가 기술 이름을 주지 않고(ProjectSkill에 skillId만), 기술 목록 API도 없다.
// 백엔드 SkillDataInitializer가 빈 DB에 넣는 순서대로 ID가 1부터 매겨진다고 가정한다.
// → DB를 비우지 않고 기술을 지우거나 순서를 바꾸면 이름이 어긋나니, 기술 목록 API가 생기면 바로 그걸로 바꾼다.
import type { SkillCategory } from '../api/projects'

export type Skill = { id: number; name: string; category: SkillCategory }

const SEED: [SkillCategory, string[]][] = [
  ['BACKEND', ['Java', 'Spring Boot', 'Spring Data JPA', 'Kotlin', 'Node.js', 'NestJS', 'Express', 'Django', 'FastAPI', 'Go', 'MySQL', 'PostgreSQL', 'MongoDB', 'Redis']],
  ['FRONTEND', ['HTML/CSS', 'JavaScript', 'TypeScript', 'React', 'Next.js', 'Vue.js', 'Tailwind CSS', 'React Native', 'Flutter', 'Swift']],
  ['DEVOPS', ['Docker', 'Kubernetes', 'AWS', 'GitHub Actions', 'Linux', 'Nginx']],
  ['AI_DATA', ['Python', 'PyTorch', 'TensorFlow', 'scikit-learn', 'Pandas', 'LangChain']],
  ['UI_UX', ['Figma', '와이어프레임', '프로토타이핑', '사용성 테스트']],
  ['PLANNING', ['요구사항 정의', '화면 설계서', 'Notion', 'Jira']],
]

export const SKILLS: Skill[] = SEED.flatMap(([category, names]) => names.map((name) => ({ name, category }))).map(
  (skill, index) => ({ id: index + 1, ...skill }),
)

const SKILL_BY_ID = new Map(SKILLS.map((skill) => [skill.id, skill]))

/** 모르는 ID면 "기술 #12"처럼 보여준다 */
export function skillName(skillId: number): string {
  return SKILL_BY_ID.get(skillId)?.name ?? `기술 #${skillId}`
}
