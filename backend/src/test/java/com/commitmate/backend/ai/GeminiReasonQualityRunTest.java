package com.commitmate.backend.ai;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 시험 입력 10개({@link AiReasonQualityRunTest#CASES})를 진짜 Gemini에 보내고 결과를 남긴다.
 *
 * <p>평소(CI·로컬 테스트)에는 돌지 않는다. 환경 변수 GEMINI_QUALITY_RUN=true 일 때만 실행하고 GEMINI_API_KEY가 필요하다.
 * MySQL은 필요 없다. 결과: backend/build/ai-quality-gemini.md
 *
 * <p>통과 = 화면에 나갈 수 있는 문장. 없음 = 호출 실패나 검사 탈락(이유는 바로 위 경고 로그에 나온다).
 * 문장이 근거와 맞는지는 사람이 읽고 판단한다.
 */
@EnabledIfEnvironmentVariable(named = "GEMINI_QUALITY_RUN", matches = "true")
class GeminiReasonQualityRunTest {

    private static final String MODEL = System.getenv().getOrDefault("GEMINI_QUALITY_MODEL", "gemini-3.5-flash-lite");

    @Test
    @DisplayName("시험 입력 10개를 Gemini에 보내고 결과를 build/ai-quality-gemini.md 로 남긴다")
    void run() throws IOException, InterruptedException {
        String key = System.getenv().getOrDefault("GEMINI_API_KEY", "");
        assertThat(key).as("GEMINI_API_KEY 환경 변수가 비어 있어요").isNotBlank();
        ReasonNarrator narrator = AiConfig.gemini(MODEL, key, 8);   // 실제 서비스와 같은 제한 시간 8초

        StringBuilder md = new StringBuilder("# Gemini 추천 이유 점검 (모델: " + MODEL + ")\n\n")
                .append("| 입력 | 결과 | 걸린 시간 | AI 문장 |\n|---|---|---|---|\n");
        int pass = 0;
        for (AiReasonQualityRunTest.Case c : AiReasonQualityRunTest.CASES) {
            long start = System.nanoTime();
            Optional<String> text = narrator.narrate(c.evidence());
            long ms = (System.nanoTime() - start) / 1_000_000;
            if (text.isPresent()) pass++;
            String verdict = text.isPresent() ? "통과" : "없음";
            String sentence = text.orElse("-").replace("\n", " ");
            System.out.printf("[%s] %s (%dms)%n    %s%n", verdict, c.title(), ms, sentence);
            md.append("| ").append(c.title()).append(" | ").append(verdict).append(" | ").append(ms).append("ms | ")
                    .append(sentence.replace("|", "\\|")).append(" |\n");
            Thread.sleep(4000);   // 무료 등급은 분당 요청 수 제한이 있어서 천천히 보낸다
        }
        md.append("\n통과 ").append(pass).append(" / ").append(AiReasonQualityRunTest.CASES.size()).append("\n");
        Path out = Path.of("build", "ai-quality-gemini.md");
        Files.createDirectories(out.getParent());
        Files.writeString(out, md);
        System.out.println("통과 " + pass + "개, 결과 저장: " + out.toAbsolutePath());

        assertThat(pass).as("하나도 통과하지 못했어요. 위 경고 로그의 status를 확인하세요").isPositive();
    }
}
