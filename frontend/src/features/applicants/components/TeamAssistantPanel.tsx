import { Alert, Badge, Button, Group, Paper, Stack, Text, TextInput } from '@mantine/core'
import { useMutation, useQuery } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { askAssistant, fetchAssistantEnabled } from '../assistantApi'

const QUESTION_MIN = 2 // 서버(AssistantQuestion)와 같은 제한
const QUESTION_MAX = 200
const EXAMPLES = [
  '지금 우리 팀에 뭐가 부족해?',
  '주말에 되는 사람 중에 누가 가장 도움이 돼?',
  '2명을 뽑는다면 누구와 누구가 좋아?',
]

/**
 * 팀장 AI 도우미 질문 칸. AI가 팀 밸런스·지원자 조회를 골라 부르고 그 결과로 답한다.
 * 답 아래에 "무엇을 확인했는지"와 서버가 계산한 실제 숫자를 같이 보여 줘서, 팀장이 AI의 말을 확인할 수 있게 한다.
 * 질문은 하나씩 따로 처리한다 (앞 질문을 기억하지 않음).
 */
export function TeamAssistantPanel({
  projectId,
  onOpenApplicant,
}: {
  projectId: number
  onOpenApplicant: (applicationId: number) => void
}) {
  const [question, setQuestion] = useState('')

  // 꺼져 있거나 확인에 실패하면 숨긴다. 도우미가 없어도 지원자 목록은 그대로 쓸 수 있다
  const { data: enabled } = useQuery({
    queryKey: ['ai', 'assistant', 'enabled', projectId],
    queryFn: ({ signal }) => fetchAssistantEnabled(projectId, signal),
    staleTime: Infinity,
    meta: { handlesError: true },
  })
  const mutation = useMutation({
    mutationFn: (text: string) => askAssistant(projectId, text),
    meta: { handlesError: true }, // 실패 문구를 질문 칸 아래에 보여 준다
  })

  if (!enabled) return null

  const ask = (text: string) => {
    setQuestion(text)
    mutation.mutate(text.trim())
  }
  const handleSubmit = (event: FormEvent) => {
    event.preventDefault()
    if (question.trim().length >= QUESTION_MIN && !mutation.isPending) ask(question)
  }
  const result = mutation.data

  return (
    <Paper withBorder radius="md" p="md">
      <Stack gap="sm">
        <Text fw={600}>AI에게 물어보기</Text>
        <form onSubmit={handleSubmit}>
          <Group gap="xs" wrap="nowrap">
            <TextInput
              style={{ flex: 1 }}
              aria-label="AI에게 물어볼 질문"
              placeholder="우리 팀과 지원자에 대해 물어보세요"
              maxLength={QUESTION_MAX}
              value={question}
              onChange={(event) => setQuestion(event.currentTarget.value)}
            />
            <Button type="submit" color="indigo" loading={mutation.isPending} disabled={question.trim().length < QUESTION_MIN}>
              물어보기
            </Button>
          </Group>
        </form>
        <Group gap="xs">
          {EXAMPLES.map((example) => (
            <Button key={example} size="compact-xs" variant="light" color="gray" disabled={mutation.isPending} onClick={() => ask(example)}>
              {example}
            </Button>
          ))}
        </Group>

        {mutation.isPending && (
          <Text size="sm" c="dimmed">
            우리 팀과 지원자를 확인하고 있어요…
          </Text>
        )}
        {mutation.isError && (
          <Alert color="red" variant="light" p="sm">
            <Text size="sm">{mutation.error.message}</Text>
          </Alert>
        )}
        {result && (
          <Alert color="indigo" variant="light" p="md">
            <Stack gap="sm">
              {result.steps.length > 0 && (
                <Group gap={6}>
                  {result.steps.map((step, index) => (
                    <Badge key={index} variant="outline" color="indigo" tt="none">
                      {index + 1}. {step}
                    </Badge>
                  ))}
                </Group>
              )}
              <Text style={{ whiteSpace: 'pre-line' }}>{result.answer}</Text>

              {result.combinations.length > 0 && (
                <Stack gap={4}>
                  <Text size="sm" fw={600}>
                    비교한 조합 중 위 {result.combinations.length}개
                  </Text>
                  {result.combinations.map((combination, index) => (
                    <Text size="sm" key={index}>
                      {index + 1}. {combination.nicknames.join(' + ')} · 합류하면 팀 커버리지 <b>{combination.coverageAfter}</b>
                    </Text>
                  ))}
                </Stack>
              )}

              {result.applicants.map((applicant) => (
                <Group key={applicant.applicationId} justify="space-between" wrap="nowrap">
                  <Text size="sm">
                    <b>{applicant.nickname}</b> · {applicant.roleName} · 매칭 {applicant.matchScore}
                    {applicant.contribution !== null && ` · 기여도 ${applicant.contribution}`} · 혼자 합류하면 커버리지{' '}
                    {applicant.coverageAfter}
                  </Text>
                  <Button size="compact-xs" variant="subtle" color="indigo" onClick={() => onOpenApplicant(applicant.applicationId)}>
                    지원자 보기
                  </Button>
                </Group>
              ))}
            </Stack>
          </Alert>
        )}
        <Text size="xs" c="dimmed">
          질문과 지원자의 기술·점수·가능 시간이 Google Gemini로 전송돼요. 이름과 연락처는 가리고 보내요. AI가 틀릴 수 있으니 지원자 정보를 직접 확인하고 결정해 주세요.
        </Text>
      </Stack>
    </Paper>
  )
}
