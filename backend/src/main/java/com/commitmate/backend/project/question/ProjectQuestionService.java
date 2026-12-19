package com.commitmate.backend.project.question;

import com.commitmate.backend.project.Project;
import com.commitmate.backend.project.ProjectErrorCode;
import com.commitmate.backend.project.ProjectException;
import com.commitmate.backend.project.ProjectRepository;
import com.commitmate.backend.project.question.dto.AnswerRequest;
import com.commitmate.backend.project.question.dto.QuestionCreateRequest;
import com.commitmate.backend.project.question.dto.QuestionResponse;
import com.commitmate.backend.user.User;
import com.commitmate.backend.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 공고 "지원 전 질문" (12/19 사용자 테스트 반영).
 * 누구나 읽고, 로그인한 사람은 질문을 남기고, 팀장만 답을 단다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProjectQuestionService {

    private final ProjectQuestionRepository questionRepository;
    private final ProjectRepository projectRepository;
    private final UserRepository userRepository;
    private final Clock clock;

    /** 공고의 질문 목록 (최근 것이 위) */
    public List<QuestionResponse> list(Long projectId) {
        findProject(projectId);   // 없는 공고면 404 PROJECT_001
        List<ProjectQuestion> questions = questionRepository.findAllByProjectIdOrderByIdDesc(projectId);

        // 질문한 사람 이름을 한 번에 가져온다 (질문마다 SELECT 하지 않게 → N+1 방지)
        Set<Long> askerIds = questions.stream().map(ProjectQuestion::getAskerId).collect(Collectors.toSet());
        Map<Long, String> names = userRepository.findAllById(askerIds).stream()
                .collect(Collectors.toMap(User::getId, User::getName));

        return questions.stream().map(q -> toResponse(q, names.get(q.getAskerId()))).toList();
    }

    /** 질문 남기기. 모집 상태와 상관없이 받는다 (마감 뒤에도 팀 분위기를 물어볼 수 있게) */
    @Transactional
    public QuestionResponse ask(Long projectId, Long userId, QuestionCreateRequest request) {
        findProject(projectId);
        ProjectQuestion saved = questionRepository.save(new ProjectQuestion(projectId, userId, request.content().strip()));
        String name = userRepository.findById(userId).map(User::getName).orElse(null);
        return toResponse(saved, name);
    }

    /** 팀장이 답 달기. 팀장이 아니면 403, 이 공고의 질문이 아니면 404 */
    @Transactional
    public QuestionResponse answer(Long projectId, Long questionId, Long userId, AnswerRequest request) {
        Project project = findProject(projectId);
        if (!project.getLeaderId().equals(userId)) {
            throw new ProjectException(ProjectErrorCode.NOT_LEADER_TO_ANSWER);   // 403 PROJECT_019
        }
        ProjectQuestion question = questionRepository.findByIdAndProjectId(questionId, projectId)
                .orElseThrow(() -> new ProjectException(ProjectErrorCode.QUESTION_NOT_FOUND));   // 404 PROJECT_018
        question.answer(request.answer().strip(), LocalDateTime.now(clock));   // 바뀐 값은 트랜잭션이 끝날 때 저장된다(변경 감지)

        String name = userRepository.findById(question.getAskerId()).map(User::getName).orElse(null);
        return toResponse(question, name);
    }

    private Project findProject(Long projectId) {
        return projectRepository.findById(projectId)
                .orElseThrow(() -> new ProjectException(ProjectErrorCode.PROJECT_NOT_FOUND));
    }

    private QuestionResponse toResponse(ProjectQuestion q, String askerName) {
        return new QuestionResponse(q.getId(), q.getContent(), askerName,
                toOffset(q.getCreatedAt()), q.getAnswer(), toOffset(q.getAnsweredAt()));
    }

    private OffsetDateTime toOffset(LocalDateTime time) {
        return time == null ? null : time.atZone(clock.getZone()).toOffsetDateTime();
    }
}
