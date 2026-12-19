// 공고 상세의 "지원 전 질문" 칸 (12/19 사용자 테스트 반영).
// 지원하기 전에 팀 분위기·담당 업무를 물어볼 곳이 없다는 의견이 있어서 만들었다.
// 누구나 읽고, 로그인한 사람은 질문을 남기고, 팀장만 답을 단다.
import { Button, Card, Group, Stack, Text, Textarea } from '@mantine/core'
import { notifications } from '@mantine/notifications'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { answerQuestion, askQuestion, fetchQuestions, type ProjectQuestion } from '../../api/questions'
import { toApiError } from '../../api/errors'
import { shortDate } from '../../lib/date'

const MAX = 300 // 질문·답 모두 300자까지 (서버와 같은 기준)

type Props = {
  projectId: number
  canAsk: boolean // 로그인했고 팀장이 아니면 true
  isLeader: boolean // 팀장이면 답 달기 칸이 보인다
}

/** 질문 한 개 + (팀장이면) 답 달기 칸 */
function QuestionItem({ projectId, question, isLeader }: { projectId: number; question: ProjectQuestion; isLeader: boolean }) {
  const queryClient = useQueryClient()
  const [draft, setDraft] = useState(question.answer ?? '') // 이미 답이 있으면 고칠 수 있게 처음 값으로 넣는다
  const [editing, setEditing] = useState(false)

  const save = useMutation({
    mutationFn: () => answerQuestion(projectId, question.questionId, draft.trim()),
    onSuccess: () => {
      setEditing(false)
      void queryClient.invalidateQueries({ queryKey: ['project-questions', projectId] }) // 목록을 다시 불러온다
    },
    onError: (error) => notifications.show({ color: 'red', title: '답을 저장하지 못했어요', message: toApiError(error).message }),
  })

  return (
    <Card withBorder radius="md" padding="sm">
      <Stack gap={6}>
        <Text size="sm" style={{ whiteSpace: 'pre-wrap' }}>
          Q. {question.content}
        </Text>
        <Text size="xs" c="dimmed">
          {question.askerName ?? '알 수 없음'} · {shortDate(question.createdAt.slice(0, 10))}
        </Text>

        {/* 답이 있고 고치는 중이 아니면 답을 보여 준다 */}
        {question.answer && !editing && (
          <Text size="sm" c="blue.8" style={{ whiteSpace: 'pre-wrap' }}>
            A. {question.answer}
          </Text>
        )}
        {!question.answer && !isLeader && (
          <Text size="xs" c="dimmed">
            팀장이 아직 답하지 않았어요
          </Text>
        )}

        {/* 팀장: 답이 없으면 바로 입력칸, 있으면 [답 고치기]를 눌러야 입력칸이 열린다 */}
        {isLeader && (question.answer === null || editing) && (
          <Group align="flex-end" wrap="nowrap">
            <Textarea
              style={{ flex: 1 }}
              size="sm"
              autosize
              minRows={1}
              maxLength={MAX}
              placeholder="답을 적어 주세요"
              value={draft}
              onChange={(event) => setDraft(event.currentTarget.value)}
            />
            <Button size="sm" loading={save.isPending} disabled={draft.trim() === ''} onClick={() => save.mutate()}>
              답하기
            </Button>
          </Group>
        )}
        {isLeader && question.answer !== null && !editing && (
          <Group justify="flex-end">
            <Button size="compact-xs" variant="subtle" onClick={() => setEditing(true)}>
              답 고치기
            </Button>
          </Group>
        )}
      </Stack>
    </Card>
  )
}

export function ProjectQuestions({ projectId, canAsk, isLeader }: Props) {
  const queryClient = useQueryClient()
  const [content, setContent] = useState('')

  const { data, isPending, isError } = useQuery({
    queryKey: ['project-questions', projectId],
    queryFn: ({ signal }) => fetchQuestions(projectId, signal),
  })

  const ask = useMutation({
    mutationFn: () => askQuestion(projectId, content.trim()),
    onSuccess: () => {
      setContent('') // 입력칸 비우기
      void queryClient.invalidateQueries({ queryKey: ['project-questions', projectId] })
      notifications.show({ color: 'teal', title: '질문을 남겼어요', message: '팀장이 답하면 여기에서 볼 수 있어요.' })
    },
    onError: (error) => notifications.show({ color: 'red', title: '질문을 남기지 못했어요', message: toApiError(error).message }),
  })

  return (
    <Stack gap="sm">
      <Text size="xs" c="dimmed">
        지원하기 전에 팀 분위기나 맡을 일을 팀장에게 물어보세요. 질문과 답은 모두에게 보여요.
      </Text>

      {canAsk && (
        <Group align="flex-end" wrap="nowrap">
          <Textarea
            style={{ flex: 1 }}
            autosize
            minRows={2}
            maxLength={MAX}
            description={`${content.length}/${MAX}`}
            placeholder="예: 회의는 대면인가요? 백엔드는 배포까지 맡나요?"
            value={content}
            onChange={(event) => setContent(event.currentTarget.value)}
          />
          <Button loading={ask.isPending} disabled={content.trim() === ''} onClick={() => ask.mutate()}>
            질문하기
          </Button>
        </Group>
      )}

      {isPending && <Text size="sm" c="dimmed">불러오는 중…</Text>}
      {isError && <Text size="sm" c="red">질문을 불러오지 못했어요.</Text>}
      {data && data.length === 0 && (
        <Text size="sm" c="dimmed">
          아직 질문이 없어요.
        </Text>
      )}
      {data?.map((question) => (
        <QuestionItem key={question.questionId} projectId={projectId} question={question} isLeader={isLeader} />
      ))}
    </Stack>
  )
}
