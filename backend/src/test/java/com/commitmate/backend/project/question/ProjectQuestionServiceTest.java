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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

/**
 * 공고 지원 전 질문 서비스 테스트 (12/19 사용자 테스트 반영).
 * DB 없이 저장소를 가짜(mock)로 바꿔서, "누가 무엇을 할 수 있는지" 규칙만 확인한다.
 */
@DisplayName("공고 지원 전 질문")
class ProjectQuestionServiceTest {

    static final Long PROJECT_ID = 10L;
    static final Long LEADER = 1L;
    static final Long APPLICANT = 2L;

    ProjectQuestionRepository questionRepository = mock(ProjectQuestionRepository.class);
    ProjectRepository projectRepository = mock(ProjectRepository.class);
    UserRepository userRepository = mock(UserRepository.class);
    Clock clock = Clock.fixed(Instant.parse("2026-12-19T12:00:00Z"), ZoneId.of("Asia/Seoul"));   // 서울 21:00으로 고정

    ProjectQuestionService service;

    @BeforeEach
    void setUp() {
        service = new ProjectQuestionService(questionRepository, projectRepository, userRepository, clock);

        Project project = mock(Project.class);              // 팀장이 LEADER인 공고
        given(project.getLeaderId()).willReturn(LEADER);
        given(projectRepository.findById(PROJECT_ID)).willReturn(Optional.of(project));

        User asker = mock(User.class);                      // 질문한 사람 "도윤"
        given(asker.getId()).willReturn(APPLICANT);
        given(asker.getName()).willReturn("도윤");
        given(userRepository.findById(APPLICANT)).willReturn(Optional.of(asker));
        given(userRepository.findAllById(any())).willReturn(List.of(asker));
    }

    @Test
    @DisplayName("질문을 남기면 앞뒤 공백을 지우고 저장하고, 질문한 사람 이름을 붙여 돌려준다")
    void ask() {
        given(questionRepository.save(any())).willAnswer(invocation -> invocation.getArgument(0));   // 받은 걸 그대로 돌려줌

        QuestionResponse res = service.ask(PROJECT_ID, APPLICANT, new QuestionCreateRequest("  회의는 대면인가요?  "));

        assertThat(res.content()).isEqualTo("회의는 대면인가요?");
        assertThat(res.askerName()).isEqualTo("도윤");
        assertThat(res.answer()).isNull();   // 아직 답 없음
    }

    @Test
    @DisplayName("없는 공고에 질문하면 404 PROJECT_001")
    void askUnknownProject() {
        given(projectRepository.findById(99L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.ask(99L, APPLICANT, new QuestionCreateRequest("질문")))
                .isInstanceOf(ProjectException.class)
                .extracting("errorCode").isEqualTo(ProjectErrorCode.PROJECT_NOT_FOUND);
    }

    @Test
    @DisplayName("팀장은 답을 달 수 있고, 답한 시각이 서울 시간으로 붙는다")
    void leaderAnswers() {
        ProjectQuestion question = new ProjectQuestion(PROJECT_ID, APPLICANT, "회의는 대면인가요?");
        given(questionRepository.findByIdAndProjectId(5L, PROJECT_ID)).willReturn(Optional.of(question));

        QuestionResponse res = service.answer(PROJECT_ID, 5L, LEADER, new AnswerRequest("주 1회 대면, 나머지는 디스코드예요"));

        assertThat(res.answer()).isEqualTo("주 1회 대면, 나머지는 디스코드예요");
        assertThat(res.answeredAt()).hasToString("2026-12-19T21:00+09:00");
    }

    @Test
    @DisplayName("팀장이 아니면 답을 달 수 없다 → 403 PROJECT_019")
    void onlyLeaderAnswers() {
        assertThatThrownBy(() -> service.answer(PROJECT_ID, 5L, APPLICANT, new AnswerRequest("제가 답할게요")))
                .isInstanceOf(ProjectException.class)
                .extracting("errorCode").isEqualTo(ProjectErrorCode.NOT_LEADER_TO_ANSWER);
    }

    @Test
    @DisplayName("다른 공고의 질문 번호로 답하면 404 PROJECT_018")
    void questionOfOtherProject() {
        given(questionRepository.findByIdAndProjectId(7L, PROJECT_ID)).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.answer(PROJECT_ID, 7L, LEADER, new AnswerRequest("답")))
                .isInstanceOf(ProjectException.class)
                .extracting("errorCode").isEqualTo(ProjectErrorCode.QUESTION_NOT_FOUND);
    }

    @Test
    @DisplayName("목록은 질문마다 이름을 따로 찾지 않고 한 번에 붙인다")
    void listWithNames() {
        given(questionRepository.findAllByProjectIdOrderByIdDesc(PROJECT_ID)).willReturn(List.of(
                new ProjectQuestion(PROJECT_ID, APPLICANT, "두 번째 질문"),
                new ProjectQuestion(PROJECT_ID, APPLICANT, "첫 번째 질문")));

        List<QuestionResponse> res = service.list(PROJECT_ID);

        assertThat(res).extracting(QuestionResponse::content).containsExactly("두 번째 질문", "첫 번째 질문");
        assertThat(res).extracting(QuestionResponse::askerName).containsOnly("도윤");
    }
}
