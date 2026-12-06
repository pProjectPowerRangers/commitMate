import { useParams } from 'react-router'
import { PagePlaceholder } from '../components/PagePlaceholder'

/** 프로젝트 등록·수정 — /projects/new 와 /projects/:projectId/edit 이 같은 화면을 쓴다 (로그인 필요) */
export default function ProjectFormPage() {
  const { projectId } = useParams()
  const isEdit = projectId !== undefined
  return <PagePlaceholder title={isEdit ? `프로젝트 수정 (#${projectId})` : '프로젝트 등록'} owner="태준" />
}
