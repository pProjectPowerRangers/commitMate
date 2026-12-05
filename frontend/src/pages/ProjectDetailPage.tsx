import { useParams } from 'react-router'
import { PagePlaceholder } from '../components/PagePlaceholder'

/** 프로젝트 상세 — 소개, 요구 기술, 현재 팀 구성, 내 매칭 미리보기, 지원하기 */
export default function ProjectDetailPage() {
  const { projectId } = useParams()
  return <PagePlaceholder title={`프로젝트 상세 (#${projectId})`} owner="태준, 서연" />
}
