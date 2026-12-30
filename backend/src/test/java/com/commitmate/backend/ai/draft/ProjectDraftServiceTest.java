package com.commitmate.backend.ai.draft;

import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.global.exception.BusinessException;
import com.commitmate.backend.skill.SkillCategory;
import com.commitmate.backend.skill.SkillResponse;
import com.commitmate.backend.skill.SkillService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

/** AI가 이상한 값을 줘도 화면에는 등록할 수 있는 값만 나가는지 확인한다. AI와 DB는 가짜다. */
class ProjectDraftServiceTest {

    private static final String DESCRIPTION = "동아리 일정과 출석을 관리하는 웹을 만들고 싶어요";

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 30);
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private final ProjectDrafter drafter = mock(ProjectDrafter.class);
    private final SkillService skillService = mock(SkillService.class);
    private final ProjectDraftService service = new ProjectDraftService(drafter, skillService,
            Clock.fixed(TODAY.atStartOfDay(SEOUL).toInstant(), SEOUL));

    @BeforeEach
    void setUp() {
        given(skillService.search(null)).willReturn(List.of(
                new SkillResponse(1L, "Java", SkillCategory.BACKEND),
                new SkillResponse(2L, "Spring Boot", SkillCategory.BACKEND),
                new SkillResponse(18L, "React", SkillCategory.FRONTEND)));
    }

    private void aiAnswers(RawDraft raw) {
        given(drafter.draft(DESCRIPTION, TODAY, List.of("Java", "Spring Boot", "React"))).willReturn(Optional.ofNullable(raw));
    }

    @Test
    @DisplayName("정상 답: 기술 이름이 DB 번호로 바뀐다")
    void normal() {
        aiAnswers(new RawDraft(List.of("WEB"),
                List.of(new RawDraft.Role("BACKEND", 2), new RawDraft.Role("FRONTEND", 1)),
                List.of(new RawDraft.Skill("Spring Boot", true, 3), new RawDraft.Skill("React", false, 1)), null, null, null));

        assertThat(service.draft(DESCRIPTION)).isEqualTo(new ProjectDraftResponse(
                List.of(ProjectField.WEB),
                List.of(new ProjectDraftResponse.Role(SkillCategory.BACKEND, 2), new ProjectDraftResponse.Role(SkillCategory.FRONTEND, 1)),
                List.of(new ProjectDraftResponse.Skill(2L, "Spring Boot", true, 3), new ProjectDraftResponse.Skill(18L, "React", false, 1)), null, null, null));
    }

    @Test
    @DisplayName("목록에 없는 분야·역할·기술은 버리고, 중복은 처음 것만, 범위 밖 숫자는 고친다")
    void cleansUp() {
        aiAnswers(new RawDraft(List.of("WEB", "BLOCKCHAIN", "WEB"),
                List.of(new RawDraft.Role("BACKEND", 99), new RawDraft.Role("BACKEND", 1),
                        new RawDraft.Role("CEO", 1), new RawDraft.Role("FRONTEND", null)),
                List.of(new RawDraft.Skill(" java ", true, 9), new RawDraft.Skill("Java", false, 1),
                        new RawDraft.Skill("COBOL", true, 2), new RawDraft.Skill("React", null, null)), null, null, null));

        assertThat(service.draft(DESCRIPTION)).isEqualTo(new ProjectDraftResponse(
                List.of(ProjectField.WEB),
                List.of(new ProjectDraftResponse.Role(SkillCategory.BACKEND, 10), new ProjectDraftResponse.Role(SkillCategory.FRONTEND, 1)),
                List.of(new ProjectDraftResponse.Skill(1L, "Java", true, 2), new ProjectDraftResponse.Skill(18L, "React", false, 2)), null, null, null));
    }

    @Test
    @DisplayName("붙여넣은 글: 연락처를 지우고 보내고, 글에 적힌 날짜는 채운다")
    void pastedPost() {
        given(drafter.draft("마감 1월 8일, 활동 1/11~2/26. 문의 [전화번호] [이메일]", TODAY, List.of("Java", "Spring Boot", "React")))
                .willReturn(Optional.of(new RawDraft(List.of("WEB"), List.of(new RawDraft.Role("BACKEND", 1)),
                        List.of(new RawDraft.Skill("Java", true, 2)), "2027-01-08", "2027-01-11", "2027-02-26")));

        ProjectDraftResponse draft = service.draft("마감 1월 8일, 활동 1/11~2/26. 문의 010-1234-5678 team@example.com");

        assertThat(draft.deadline()).isEqualTo("2027-01-08");
        assertThat(draft.startDate()).isEqualTo("2027-01-11");
        assertThat(draft.endDate()).isEqualTo("2027-02-26");
    }

    @Test
    @DisplayName("AI 실패, 또는 쓸 수 있는 역할·기술이 하나도 없으면 AI_001")
    void failed() {
        aiAnswers(null);
        assertFailed();

        aiAnswers(new RawDraft(List.of("WEB"), List.of(new RawDraft.Role("BACKEND", 1)),
                List.of(new RawDraft.Skill("COBOL", true, 2)), null, null, null));
        assertFailed();

        aiAnswers(new RawDraft(null, null, null, null, null, null));
        assertFailed();
    }

    private void assertFailed() {
        assertThatThrownBy(() -> service.draft(DESCRIPTION)).isInstanceOfSatisfying(BusinessException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(AiErrorCode.DRAFT_FAILED));
    }
}
