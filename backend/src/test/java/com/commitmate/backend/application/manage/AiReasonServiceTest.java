package com.commitmate.backend.application.manage;

import com.commitmate.backend.ai.GeminiReasonNarrator;
import com.commitmate.backend.ai.ReasonEvidence;
import com.commitmate.backend.ai.ReasonNarrator;
import com.commitmate.backend.application.ApplicationStatus;
import com.commitmate.backend.application.manage.dto.AiReasonResponse;
import com.commitmate.backend.application.manage.dto.ApplicantDetailResponse;
import com.commitmate.backend.application.manage.dto.ApplicantListResponse;
import com.commitmate.backend.matching.SkillEffect;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class AiReasonServiceTest {

    private final ApplicantQueryService queryService = mock(ApplicantQueryService.class);

    /** 받은 근거를 저장하고 정해 둔 답을 돌려주는 가짜 AI */
    private static class FakeNarrator implements ReasonNarrator {
        final List<ReasonEvidence> received = new ArrayList<>();
        Optional<String> answer = Optional.of("팀에 없는 React를 채워 줘요. 프론트엔드에 바로 도움이 돼요.");

        @Override
        public Optional<String> narrate(ReasonEvidence evidence) {
            received.add(evidence);
            return answer;
        }
    }

    @Test
    @DisplayName("검토 중 지원자: 상세의 계산값을 근거로 넘기고 AI 문장을 돌려준다")
    void pending() {
        FakeNarrator narrator = new FakeNarrator();
        given(queryService.detail(1L, 12L, 301L)).willReturn(detail(new ApplicantDetailResponse.Coverage(60, 100), 100));

        AiReasonResponse response = new AiReasonService(queryService, narrator).aiReason(1L, 12L, 301L);

        assertThat(response.text()).isEqualTo("팀에 없는 React를 채워 줘요. 프론트엔드에 바로 도움이 돼요.");
        ReasonEvidence e = narrator.received.getFirst();
        assertThat(e.roleName()).isEqualTo("프론트엔드");
        assertThat(e.contribution()).isEqualTo(100);
        assertThat(e.coverageBefore()).isEqualTo(60);
        assertThat(e.coverageAfter()).isEqualTo(100);
        assertThat(e.matchScore()).isEqualTo(47);
        assertThat(e.skills()).containsExactly(new ReasonEvidence.SkillLine("React", true, 3, 3, 0, "FILLS"));
        assertThat(e.reasons()).containsExactly("팀에 부족한 필수 기술을 채워요: React");
    }

    @Test
    @DisplayName("PENDING이 아니면(coverage null) AI를 부르지 않고 text = null")
    void notPending() {
        FakeNarrator narrator = new FakeNarrator();
        given(queryService.detail(1L, 12L, 301L)).willReturn(detail(null, null));

        AiReasonResponse response = new AiReasonService(queryService, narrator).aiReason(1L, 12L, 301L);

        assertThat(response.text()).isNull();
        assertThat(narrator.received).isEmpty();
    }

    @Test
    @DisplayName("AI가 빈 값(꺼짐·실패)이면 text = null")
    void narratorEmpty() {
        FakeNarrator narrator = new FakeNarrator();
        narrator.answer = Optional.empty();
        given(queryService.detail(1L, 12L, 301L)).willReturn(detail(new ApplicantDetailResponse.Coverage(60, 100), 100));

        assertThat(new AiReasonService(queryService, narrator).aiReason(1L, 12L, 301L).text()).isNull();
    }

    @Test
    @DisplayName("개인정보: 닉네임·지원 동기는 밖(Gemini)으로 나가는 요청에 들어가지 않는다")
    void requestHasNoPersonalInfo() {
        given(queryService.detail(1L, 12L, 301L)).willReturn(detail(new ApplicantDetailResponse.Coverage(60, 100), 100));
        RestClient.Builder builder = RestClient.builder().baseUrl(GeminiReasonNarrator.BASE_URL);
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        List<String> sent = new ArrayList<>();
        server.expect(request -> sent.add(((MockClientHttpRequest) request).getBodyAsString()))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        new AiReasonService(queryService, new GeminiReasonNarrator(builder.build(), "gemini-test")).aiReason(1L, 12L, 301L);

        assertThat(sent).singleElement().asString()
                .contains("프론트엔드", "React")            // 근거는 들어 있고
                .doesNotContain("지원자B", "동기");           // detail()의 닉네임·지원 동기는 없다
    }

    private static ApplicantDetailResponse detail(ApplicantDetailResponse.Coverage coverage, Integer contribution) {
        return new ApplicantDetailResponse(
                301L,
                new ApplicantDetailResponse.Applicant(41L, "지원자B", null, null, null, null, null, null, null),
                new ApplicantDetailResponse.Role(22L, "FRONTEND", "프론트엔드", 1),
                coverage == null ? ApplicationStatus.APPROVED : ApplicationStatus.PENDING,
                OffsetDateTime.parse("2026-12-12T10:00:00+09:00"),
                "동기",
                47,
                new ApplicantDetailResponse.Scores(60, 0, 100),
                contribution,
                coverage,
                List.of(new ApplicantDetailResponse.SkillRow(5L, "React", "REQUIRED", 3, 3, 0,
                        coverage == null ? null : SkillEffect.FILLS)),
                List.of(),
                new ApplicantListResponse.Summary(List.of(), List.of(), true),
                List.of("팀에 부족한 필수 기술을 채워요: React"),
                List.of());
    }
}
