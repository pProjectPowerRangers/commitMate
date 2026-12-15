package com.commitmate.backend.ai;

import com.anthropic.bedrock.backends.BedrockMantleBackend;
import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.models.messages.ContentBlock;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.StopReason;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import static com.commitmate.backend.ai.ReasonEvidence.SkillLine;

/**
 * AI 품질 점검: 시험 입력 10개를 진짜 Bedrock에 보내고 결과를 표로 남긴다.
 *
 * <p>평소(CI·로컬 테스트)에는 돌지 않는다. 환경 변수 AI_QUALITY_RUN=true 일 때만 실행.
 * 결과: backend/build/ai-quality.md (입력 번호, 자동 판정, AI 문장 원문)
 *
 * <p>자동 판정
 * <ul>
 *   <li>실패: 호출 오류, 정상 종료 아님(거절·잘림), ReasonGuard 탈락(숫자·근거 밖 영어·200자 초과)</li>
 *   <li>통과: 화면에 나갈 수 있는 문장. 사람이 읽고 "정상" 또는 "판단 불가"로 최종 판정한다</li>
 * </ul>
 */
@EnabledIfEnvironmentVariable(named = "AI_QUALITY_RUN", matches = "true")
class AiReasonQualityRunTest {

    private static final String MODEL = System.getenv().getOrDefault("AI_QUALITY_MODEL", "anthropic.claude-opus-5-5");

    // 시연 프로젝트: Java·Spring Boot·React 필수(요구 레벨 2), Docker 우대(요구 레벨 2), 팀장 Java 3·Spring Boot 3 → 커버리지 60
    private static SkillLine java(int lv, int team, String effect) { return new SkillLine("Java", true, 2, lv, team, effect); }
    private static SkillLine spring(int lv, int team, String effect) { return new SkillLine("Spring Boot", true, 2, lv, team, effect); }
    private static SkillLine react(int lv, int team, String effect) { return new SkillLine("React", true, 2, lv, team, effect); }
    private static SkillLine docker(int lv, int team, String effect) { return new SkillLine("Docker", false, 2, lv, team, effect); }

    record Case(String title, ReasonEvidence evidence) {}

    static final List<Case> CASES = List.of(
            new Case("1. 빈칸을 모두 채움 (시연 A)", new ReasonEvidence("프론트엔드", 100, 60, 100, 47,
                    List.of(java(1, 3, "ALREADY_COVERED"), spring(0, 3, "ALREADY_COVERED"), react(3, 0, "FILLS"), docker(2, 0, "FILLS")),
                    List.of("팀에 부족한 필수 기술을 채워요: React", "팀에 부족한 우대 기술을 채워요: Docker"))),
            new Case("2. 팀에 이미 있는 기술 위주 (시연 B)", new ReasonEvidence("백엔드", 13, 60, 65, 79,
                    List.of(java(4, 3, "ALREADY_COVERED"), spring(4, 3, "ALREADY_COVERED"), react(0, 0, "NO_GAIN"), docker(1, 0, "FILLS")),
                    List.of("우대 기술 레벨을 올려 줘요(요구 레벨엔 못 미쳐요): Docker", "가능 시간과 시간대가 프로젝트와 맞아요"))),
            new Case("3. 필수 기술을 반만 채움 (시연 C)", new ReasonEvidence("프론트엔드", 38, 60, 75, 40,
                    List.of(java(0, 3, "ALREADY_COVERED"), spring(0, 3, "ALREADY_COVERED"), react(1, 0, "FILLS"), docker(0, 0, "NO_GAIN")),
                    List.of("필수 기술 레벨을 올려 줘요(요구 레벨엔 못 미쳐요): React"))),
            new Case("4. 팀이 이미 100 (기여도 없음)", new ReasonEvidence("백엔드", null, 100, 100, 62,
                    List.of(java(3, 3, "ALREADY_COVERED"), spring(2, 3, "ALREADY_COVERED"), react(0, 2, "ALREADY_COVERED"), docker(0, 2, "ALREADY_COVERED")),
                    List.of("관심 분야가 프로젝트와 겹쳐요"))),
            new Case("5. 요구 기술이 하나도 없음", new ReasonEvidence("백엔드", 0, 60, 60, 12,
                    List.of(java(0, 3, "ALREADY_COVERED"), spring(0, 3, "ALREADY_COVERED"), react(0, 0, "NO_GAIN"), docker(0, 0, "NO_GAIN")),
                    List.of())),
            new Case("6. 우대 기술만 채움", new ReasonEvidence("데브옵스", 25, 60, 70, 30,
                    List.of(java(0, 3, "ALREADY_COVERED"), spring(0, 3, "ALREADY_COVERED"), react(0, 0, "NO_GAIN"), docker(3, 0, "FILLS")),
                    List.of("팀에 부족한 우대 기술을 채워요: Docker"))),
            new Case("7. 숫자·점이 들어간 기술 이름 (Vue3·Node.js)", new ReasonEvidence("풀스택", 100, 50, 100, 71,
                    List.of(new SkillLine("Vue3", true, 2, 3, 0, "FILLS"), new SkillLine("Node.js", true, 2, 2, 2, "ALREADY_COVERED")),
                    List.of("팀에 부족한 필수 기술을 채워요: Vue3"))),
            new Case("8. AI·데이터 역할 (Python·PyTorch)", new ReasonEvidence("AI·데이터", 100, 29, 100, 66,
                    List.of(new SkillLine("Python", true, 3, 4, 1, "FILLS"), new SkillLine("PyTorch", true, 2, 2, 0, "FILLS"),
                            new SkillLine("SQL", false, 2, 0, 2, "ALREADY_COVERED")),
                    List.of("팀에 부족한 필수 기술을 채워요: Python·PyTorch", "관심 분야가 프로젝트와 겹쳐요"))),
            new Case("9. 요구 기술 6개 (긴 근거)", new ReasonEvidence("백엔드", 81, 43, 89, 58,
                    List.of(java(3, 0, "FILLS"), spring(2, 0, "FILLS"), react(0, 3, "ALREADY_COVERED"), docker(1, 0, "FILLS"),
                            new SkillLine("MySQL", true, 2, 0, 2, "ALREADY_COVERED"), new SkillLine("AWS", false, 2, 0, 0, "NO_GAIN")),
                    List.of("팀에 부족한 필수 기술을 채워요: Java·Spring Boot", "우대 기술 레벨을 올려 줘요(요구 레벨엔 못 미쳐요): Docker"))),
            new Case("10. 규칙 이유 없음 + 기획 역할", new ReasonEvidence("기획", 43, 13, 50, 35,
                    List.of(new SkillLine("요구사항 정리", true, 2, 1, 0, "FILLS"), new SkillLine("Figma", false, 2, 0, 1, "NO_GAIN")),
                    List.of()))
    );

    @Test
    @DisplayName("시험 입력 10개를 Bedrock에 보내고 결과를 build/ai-quality.md 로 남긴다")
    void run() throws IOException {
        AnthropicClient client = AnthropicOkHttpClient.builder()
                .backend(BedrockMantleBackend.fromEnv())
                .timeout(Duration.ofSeconds(30))
                .maxRetries(0)
                .build();

        StringBuilder md = new StringBuilder("# AI 추천 이유 품질 점검 (시험 입력 10개)\n\n")
                .append("- 실행: ").append(LocalDateTime.now()).append(" · 모델: ").append(MODEL).append("\n")
                .append("- 자동 판정이 '통과'인 문장은 사람이 근거와 비교해 '정상' 또는 '판단 불가'로 최종 판정 칸을 채운다\n\n")
                .append("| 번호 | 입력 | 자동 판정 | 이유 | 최종 판정 (사람) | AI 문장 원문 |\n|---|---|---|---|---|---|\n");
        int pass = 0, fail = 0;

        for (Case c : CASES) {
            String verdict;
            String why;
            String raw = "";
            try {
                Message message = client.messages().create(MessageCreateParams.builder()
                        .model(MODEL)
                        .maxTokens(1024)
                        .outputConfig(OutputConfig.builder().effort(OutputConfig.Effort.LOW).build())
                        .system(ReasonPrompt.SYSTEM)
                        .addUserMessage(ReasonPrompt.user(c.evidence()))
                        .build());
                raw = message.content().stream().filter(ContentBlock::isText)
                        .map(b -> b.asText().text()).findFirst().orElse("");
                boolean finished = message.stopReason().map(StopReason.END_TURN::equals).orElse(false);
                if (!finished) {
                    verdict = "실패";
                    why = "정상 종료 아님: " + message.stopReason().map(Object::toString).orElse("없음");
                } else if (ReasonGuard.check(raw, c.evidence().skillNames()).isEmpty()) {
                    verdict = "실패";
                    why = "ReasonGuard 탈락";
                } else {
                    verdict = "통과";
                    why = "-";
                }
            } catch (RuntimeException e) {
                verdict = "실패";
                why = "호출 오류: " + e.getClass().getSimpleName();
            }
            if (verdict.equals("통과")) pass++; else fail++;
            System.out.printf("[%s] %s → %s (%s)%n    %s%n", verdict, c.title(), verdict, why, raw.replace("\n", " "));
            md.append("| ").append(c.title(), 0, c.title().indexOf('.')).append(" | ").append(c.title().substring(c.title().indexOf('.') + 2))
                    .append(" | ").append(verdict).append(" | ").append(why).append(" |  | ")
                    .append(raw.replace("\n", " ").replace("|", "\\|")).append(" |\n");
        }
        md.append("\n**자동 판정: 통과 ").append(pass).append(" / 실패 ").append(fail).append(" (10개 중)**\n")
                .append("\n최종 판정 기준: 정상 = 근거와 맞고 두 문장 · 판단 불가 = 근거와 맞는지 애매하거나 사람마다 판단이 갈림\n");
        Path out = Path.of("build", "ai-quality.md");
        Files.createDirectories(out.getParent());
        Files.writeString(out, md);
        System.out.println("결과 저장: " + out.toAbsolutePath());
    }
}
