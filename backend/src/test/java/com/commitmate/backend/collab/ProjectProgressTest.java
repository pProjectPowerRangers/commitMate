package com.commitmate.backend.collab;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 진행 단계 규칙 (DB 없이 엔티티만): 2~10개, 이름 1~20자(앞뒤 공백 제외), 지금 단계 번호는 목록 안 */
@DisplayName("진행 단계 규칙")
class ProjectProgressTest {

    static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 15, 13, 0);

    @Test @DisplayName("이름 앞뒤 공백은 지우고 저장한다")
    void stripNames() {
        ProjectProgress progress = new ProjectProgress(1L, List.of("  기획 ", "개발"), 1, 10L, NOW);

        assertThat(progress.getStages()).containsExactly("기획", "개발");
        assertThat(progress.getCurrentIndex()).isEqualTo(1);
    }

    @Test @DisplayName("단계는 2~10개만")
    void stageCount() {
        assertThat(ProjectProgress.isValid(names(1), 0)).isFalse();
        assertThat(ProjectProgress.isValid(names(2), 0)).isTrue();
        assertThat(ProjectProgress.isValid(names(10), 0)).isTrue();
        assertThat(ProjectProgress.isValid(names(11), 0)).isFalse();
    }

    @Test @DisplayName("이름은 1~20자이고, 공백만 있으면 빈 이름이라 400 COLLAB_009")
    void nameLength() {
        assertThat(ProjectProgress.isValid(List.of("가".repeat(20), "개발"), 0)).isTrue();
        assertThat(ProjectProgress.isValid(List.of("가".repeat(21), "개발"), 0)).isFalse();
        // 공백 제거는 생성자(change)에서 하므로 생성자로 확인한다
        assertThatThrownBy(() -> new ProjectProgress(1L, List.of("   ", "개발"), 0, 10L, NOW))
                .isInstanceOf(CollabException.class)
                .extracting("errorCode").isEqualTo(CollabErrorCode.INVALID_PROGRESS);
    }

    @Test @DisplayName("지금 단계 번호는 0 ~ (개수 - 1)")
    void currentIndexRange() {
        assertThat(ProjectProgress.isValid(names(3), -1)).isFalse();
        assertThat(ProjectProgress.isValid(names(3), 0)).isTrue();
        assertThat(ProjectProgress.isValid(names(3), 2)).isTrue();
        assertThat(ProjectProgress.isValid(names(3), 3)).isFalse();
    }

    @Test @DisplayName("기본 단계는 6개이고 규칙을 지킨다")
    void defaults() {
        assertThat(ProjectProgress.DEFAULT_STAGES).hasSize(6);
        assertThat(ProjectProgress.isValid(ProjectProgress.DEFAULT_STAGES, 0)).isTrue();
    }

    /** "단계1", "단계2", ... n개 */
    static List<String> names(int n) {
        return IntStream.rangeClosed(1, n).mapToObj(i -> "단계" + i).toList();
    }
}