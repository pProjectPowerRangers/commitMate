// 링크 모음에서 쓰는 주소 계산
/** 주소로 아이콘 글자·색을 고른다. 모르는 주소면 제목 앞 두 글자 */
export function linkBadge(link: { title: string; url: string }) {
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
export function displayUrl(url: string) {
  return url.replace(/^https?:\/\//i, '').replace(/\/$/, '')
}

/** http(s)가 없으면 https://를 붙인다 */
export function normalizeUrl(value: string) {
  const url = value.trim()
  return /^https?:\/\//i.test(url) ? url : `https://${url}`
}

/** 주소를 붙여 넣었는데 제목이 비어 있으면 채워 줄 제목 */
export function suggestTitle(url: string) {
  const host = hostOf(normalizeUrl(url))
  if (host.includes('github')) return 'GitHub 저장소'
  if (host.includes('discord')) return 'Discord 채널'
  if (host.includes('figma')) return 'Figma 화면 설계'
  if (host.includes('notion')) return '회의록 (Notion)'
  return ''
}

export const TITLE_EXAMPLES = ['GitHub 저장소', 'Discord 채널', 'Figma 화면 설계', '회의록 (Notion)']
