import { Button, Center, Group, Pagination, SimpleGrid, Stack, Text, Title } from '@mantine/core'
import { useDebouncedCallback } from '@mantine/hooks'
import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { Link, useSearchParams } from 'react-router'
import { fetchProjects, type ProjectField, type ProjectSearch } from '../api/projects'
import { PageLoader } from '../components/PageLoader'
import { ProjectCard } from '../components/project/ProjectCard'
import { ProjectFilters } from '../components/project/ProjectFilters'
import { FIELD_LABELS } from '../constants/labels'
import { RecommendedSection } from '../features/recommended/RecommendedSection'

// 검색 조건은 URL에 둔다 → 상세에 갔다가 뒤로 와도, 링크를 공유해도 같은 목록이 보인다
// ?q=검색어&field=WEB&field=AI&skill=1&skill=4&all=1&page=2
// - 기본은 "모집 중만"이라 끌 때만 all=1
// - page는 URL에서만 1부터 (서버는 0부터)
const FIELDS = Object.keys(FIELD_LABELS) as ProjectField[]

function readSearch(params: URLSearchParams): Required<Omit<ProjectSearch, 'size'>> {
  return {
    keyword: params.get('q') ?? '',
    field: params.getAll('field').filter((v): v is ProjectField => FIELDS.includes(v as ProjectField)),
    skillIds: params
      .getAll('skill')
      .map(Number)
      .filter((v) => Number.isInteger(v) && v > 0),
    recruiting: params.get('all') !== '1',
    page: Math.max(Number(params.get('page')) || 1, 1) - 1,
  }
}

/** 홈 / 프로젝트 목록 — 검색창, 분야·기술·모집 중 필터, 프로젝트 카드 */
export default function ProjectListPage() {
  const [params, setParams] = useSearchParams()
  const search = readSearch(params)

  // 조건이 바뀌면 1페이지로. 필터 조작은 히스토리를 쌓지 않는다 (뒤로 가기 = 이전 화면)
  const update = (change: (next: URLSearchParams) => void) => {
    setParams(
      (prev) => {
        const next = new URLSearchParams(prev)
        change(next)
        next.delete('page')
        return next
      },
      { replace: true },
    )
  }
  const setList = (key: string, values: (string | number)[]) =>
    update((next) => {
      next.delete(key)
      values.forEach((v) => next.append(key, String(v)))
    })

  // 검색어는 입력칸에 바로 보이고, URL(=서버 요청)에는 입력이 멈추고 300ms 뒤에 반영
  const [keywordInput, setKeywordInput] = useState(search.keyword)
  const commitKeyword = useDebouncedCallback((value: string) => {
    update((next) => (value.trim() ? next.set('q', value) : next.delete('q')))
  }, 300)
  // 뒤로 가기·초기화 등으로 URL의 검색어가 바뀌면 입력칸도 맞춘다 (effect 대신 렌더 중에 맞추는 React 권장 방식)
  const [syncedKeyword, setSyncedKeyword] = useState(search.keyword)
  if (syncedKeyword !== search.keyword) {
    setSyncedKeyword(search.keyword)
    setKeywordInput(search.keyword)
  }

  const { data, isPending, isError, error, refetch, isFetching, isPlaceholderData } = useQuery({
    queryKey: ['projects', 'list', search],
    queryFn: ({ signal }) => fetchProjects(search, signal),
    // 조건을 바꾸는 동안 이전 결과를 그대로 보여줘서 화면이 깜빡이지 않게
    placeholderData: keepPreviousData,
    // 에러는 아래에서 직접 보여준다 (토스트와 중복 방지)
    meta: { handlesError: true },
  })

  const canReset = Boolean(search.keyword || search.field.length || search.skillIds.length || !search.recruiting)

  return (
    <Stack gap="lg">
      <Group justify="space-between">
        <div>
          <Title order={2}>프로젝트 찾기</Title>
          <Text c="dimmed" size="sm">
            필요한 기술과 남은 자리를 보고 함께할 프로젝트를 골라 보세요.
          </Text>
        </div>
        <Button component={Link} to="/projects/new">
          프로젝트 등록
        </Button>
      </Group>

      {/* C-11 홈 추천: 로그인했고 추천이 있을 때만 보임 */}
      <RecommendedSection />

      <ProjectFilters
        keyword={keywordInput}
        onKeywordChange={(value) => {
          setKeywordInput(value)
          commitKeyword(value)
        }}
        fields={search.field}
        onFieldsChange={(value) => setList('field', value)}
        skillIds={search.skillIds}
        onSkillIdsChange={(value) => setList('skill', value)}
        recruiting={search.recruiting}
        onRecruitingChange={(value) => update((next) => (value ? next.delete('all') : next.set('all', '1')))}
        canReset={canReset}
        onReset={() => {
          commitKeyword.cancel() // 아직 반영 안 된 검색어 예약 취소
          setKeywordInput('')
          setParams(new URLSearchParams(), { replace: true })
        }}
      />

      {isPending ? (
        <PageLoader />
      ) : isError && !data ? (
        <Center h={240}>
          <Stack align="center" gap="xs">
            <Text fw={600}>프로젝트를 불러오지 못했어요</Text>
            <Text c="dimmed" size="sm">
              {error.message}
            </Text>
            <Button variant="light" loading={isFetching} onClick={() => void refetch()}>
              다시 시도
            </Button>
          </Stack>
        </Center>
      ) : data.content.length === 0 && data.totalElements > 0 ? (
        // 주소창에 직접 넣은 page가 범위를 넘은 경우
        <Center h={240}>
          <Stack align="center" gap="xs">
            <Text fw={600}>이 페이지에는 프로젝트가 없어요</Text>
            <Button variant="light" onClick={() => update(() => {})}>
              첫 페이지로
            </Button>
          </Stack>
        </Center>
      ) : data.content.length === 0 ? (
        <Center h={240}>
          <Stack align="center" gap="xs">
            <Text fw={600}>조건에 맞는 프로젝트가 없어요</Text>
            <Text c="dimmed" size="sm">
              {canReset ? '필터를 줄이거나 다른 검색어로 찾아보세요.' : '첫 프로젝트를 등록해 보세요.'}
            </Text>
          </Stack>
        </Center>
      ) : (
        <Stack gap="lg" style={{ opacity: isPlaceholderData ? 0.6 : 1, transition: 'opacity 150ms' }}>
          <Text size="sm" c="dimmed">
            {data.totalElements}개의 프로젝트
          </Text>
          <SimpleGrid cols={3} spacing="md">
            {data.content.map((project) => (
              <ProjectCard key={project.id} project={project} />
            ))}
          </SimpleGrid>
          {data.totalPages > 1 && (
            <Center>
              <Pagination
                total={data.totalPages}
                value={data.page + 1}
                onChange={(page) => {
                  setParams((prev) => {
                    const next = new URLSearchParams(prev)
                    if (page === 1) next.delete('page')
                    else next.set('page', String(page))
                    return next
                  })
                  window.scrollTo({ top: 0 })
                }}
              />
            </Center>
          )}
        </Stack>
      )}
    </Stack>
  )
}
