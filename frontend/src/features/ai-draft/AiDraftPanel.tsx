import { Alert, Button, Group, Text } from '@mantine/core'
import { useMutation, useQuery } from '@tanstack/react-query'
import { createDraft, fetchDraftEnabled, type ProjectDraft } from '../../api/aiDraft'

const DESCRIPTION_MIN = 10 // 서버(ProjectDraftRequest)와 같은 제한

/**
 * 소개 글(직접 쓴 글이나 붙여넣은 모집 글)로 분야·모집 역할·요구 기술 칸을 채우는 버튼. 날짜는 글에 적힌 것만 채운다.
 * AI는 제안만 한다: 채운 값은 폼에서 고칠 수 있고, 등록을 눌러야 저장된다. 마음에 안 들면 되돌리기로 이전 값을 살린다.
 */
export function AiDraftPanel({
  description,
  onApply,
  onUndo,
}: {
  description: string
  onApply: (draft: ProjectDraft) => void
  onUndo: () => void
}) {
  // 꺼져 있거나 확인에 실패하면 버튼을 숨긴다. AI가 없어도 직접 입력해서 등록할 수 있으니 에러는 띄우지 않는다
  const { data: enabled } = useQuery({
    queryKey: ['ai', 'project-draft', 'enabled'],
    queryFn: ({ signal }) => fetchDraftEnabled(signal),
    staleTime: Infinity,
    meta: { handlesError: true },
  })
  const mutation = useMutation({
    mutationFn: createDraft,
    onSuccess: onApply,
    meta: { handlesError: true }, // 실패 문구를 버튼 바로 아래에 보여 준다
  })

  if (!enabled) return null

  const tooShort = description.trim().length < DESCRIPTION_MIN

  return (
    <div>
      <Group gap="sm">
        <Button
          variant="light"
          color="indigo"
          loading={mutation.isPending}
          disabled={tooShort}
          onClick={() => mutation.mutate(description.trim())}
        >
          AI로 초안 채우기
        </Button>
        <Text size="xs" c="dimmed" style={{ flex: 1 }}>
          {tooShort
            ? `소개를 ${DESCRIPTION_MIN}자 이상 적거나, 다른 곳에 올린 모집 글을 붙여 넣으면 나머지 칸을 채워 드려요.`
            : '소개 글이 Google Gemini로 전송돼요. 전화번호·이메일·링크는 지우고 보내요. 이름이나 메신저 아이디는 직접 빼 주세요.'}
        </Text>
      </Group>
      {mutation.isSuccess && (
        <Alert color="indigo" variant="light" mt="sm" p="sm">
          <Group justify="space-between" wrap="nowrap">
            <Text size="sm">AI가 분야·모집 역할·요구 기술을 채웠어요. 날짜는 글에 적힌 것만 채워요. 우리 팀에 맞는지 확인하고 고쳐 주세요.</Text>
            <Button
              variant="subtle"
              color="indigo"
              size="xs"
              style={{ flexShrink: 0 }}
              onClick={() => {
                onUndo()
                mutation.reset()
              }}
            >
              되돌리기
            </Button>
          </Group>
        </Alert>
      )}
      {mutation.isError && (
        <Alert color="red" variant="light" mt="sm" p="sm">
          <Text size="sm">{mutation.error.message}</Text>
        </Alert>
      )}
    </div>
  )
}
