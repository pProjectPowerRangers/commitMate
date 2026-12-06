package com.commitmate.backend.application;

import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.project.Project;
import com.commitmate.backend.project.ProjectRole;
import com.commitmate.backend.skill.SkillCategory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.*;

/**
 * 지원서 엔티티 단위 테스트. 스프링·DB 없이 돈다 (MySQL 꺼져 있어도 통과).
 */
@DisplayName("지원서 엔티티 (C-2)")   // 테스트 결과 창에 클래스 이름 대신 이 한글 이름이 보임.
class ApplicationTest {

    // 고정시간
    static final LocalDateTime T1 = LocalDateTime.of(2026, 12, 2, 10, 0);
    static final LocalDateTime T2 = LocalDateTime.of(2026, 12, 3, 15, 30);

    /** DB 없이 쓰는 프로젝트 (id 없음). BACKEND·FRONTEND를 모집한다 */
    static Project newProject() {
        LocalDate deadline = LocalDate.of(2026, 12, 20);
        Project project = Project.builder()
                .leaderId(1L)
                .title("CommitMate")
                .description("팀 빌딩 서비스")
                .fields(Set.of(ProjectField.WEB))
                .deadline(deadline)
                .startDate(deadline.plusDays(1))
                .endDate(deadline.plusDays(30))
                .weeklyHours(10)
                .timeSlots(Set.of(TimeSlot.WEEKEND))
                .build();
        project.addRole(SkillCategory.BACKEND, 2);
        project.addRole(SkillCategory.FRONTEND, 1);
        return project;
    }

    static final Project PROJECT = newProject();
    static final ProjectRole BACKEND = PROJECT.findRole(SkillCategory.BACKEND).orElseThrow();
    static final ProjectRole FRONTEND = PROJECT.findRole(SkillCategory.FRONTEND).orElseThrow();
    /** 다른 프로젝트의 BACKEND 역할 (소속 검사용) */
    static final ProjectRole OTHER_PROJECT_ROLE = newProject().findRole(SkillCategory.BACKEND).orElseThrow();

    /** 프로젝트 1번, 역할 10번에 사용자 100번이 지원한 지원서 (PENDING) */
    static Application pending() {
        return Application.submit(PROJECT, BACKEND, 100L, "백엔드 하고 싶어요", T1);
    }

    /** 원하는 상태의 지원서를 공개 메서드만으로 만든다 (setter가 없으니까) */
    static Application inStatus(ApplicationStatus status) {
        Application a = pending();
        switch (status) {
            case PENDING -> { }
            case APPROVED -> a.approve();
            case REJECTED -> a.reject();
            case CANCELED -> a.cancel();
        }
        return a;
    }

    // @Nested: 주제별 묶음
    @Nested @DisplayName("지원하기")
    class Submit {
        @Test @DisplayName("새 지원서는 PENDING, 입력값이 그대로 들어간다")
        void startsPending() {
            Application a = pending();
            assertThat(a.getStatus()).isEqualTo(ApplicationStatus.PENDING); // AssertJ 문법."a의 상태가 PENDING과 같다고 단언한다.".
            assertThat(a.isPending()).isTrue();
            assertThat(a.getProject()).isSameAs(PROJECT);
            assertThat(a.getRole()).isSameAs(BACKEND);
            assertThat(a.getApplicantId()).isEqualTo(100L);
            assertThat(a.getMotivation()).isEqualTo("백엔드 하고 싶어요");
            assertThat(a.getAppliedAt()).isEqualTo(T1);
        }

        @Test @DisplayName("프로젝트·역할·지원자·시간 중 하나라도 null이면 예외")
        void requiresIds() {    // () -> ...는 람다. "이 코드를 지금 실행하지 말고 들고 있어"라는 뜻.
            assertThatNullPointerException().isThrownBy(() -> Application.submit(null, BACKEND, 100L, "동기", T1));
            assertThatNullPointerException().isThrownBy(() -> Application.submit(PROJECT, null, 100L, "동기", T1));
            assertThatNullPointerException().isThrownBy(() -> Application.submit(PROJECT, BACKEND, null, "동기", T1));
            assertThatNullPointerException().isThrownBy(() -> Application.submit(PROJECT, BACKEND, 100L, "동기", null));
        }
    }

    @Nested @DisplayName("지원 동기 검증")
    class Motivation {
        @Test @DisplayName("500자는 통과, 501자는 예외")
        void max500() {
            assertThatCode(() -> Application.submit(PROJECT, BACKEND, 100L, "가".repeat(500), T1)).doesNotThrowAnyException();
            assertThatThrownBy(() -> Application.submit(PROJECT, BACKEND, 100L, "가".repeat(501), T1))
                    .isInstanceOf(ApplyException.class)
                    .hasFieldOrPropertyWithValue("errorCode", ApplyErrorCode.INVALID_MOTIVATION)
                    .hasMessageContaining("500자");
        }

        @Test @DisplayName("이모지는 1글자로 센다: 😀 500개 통과 (length()로 세면 1000이라 실패했을 것)")
        void countsEmojiAsOne() {
            String emojis = "😀".repeat(500);
            assertThat(emojis.length()).isEqualTo(1000); // 자바 length()는 2로 셈
            assertThatCode(() -> Application.submit(PROJECT, BACKEND, 100L, emojis, T1)).doesNotThrowAnyException();
        }

        @Test @DisplayName("앞뒤 공백은 빼고 저장하고, 글자 수에도 안 들어간다")
        void strips() {
            Application a = Application.submit(PROJECT, BACKEND, 100L, "  " + "가".repeat(500) + "\n", T1);
            assertThat(a.getMotivation()).hasSize(500);
        }

        @Test @DisplayName("null·빈 문자열·공백만 있으면 예외")
        void blankNotAllowed() {
            for (String blank : new String[]{null, "", "   ", "\n\t"}) {    // null, 빈 문자열, 공백, 줄바꿈·탭 네 가지를 반복문으로 한 번에 확인.
                assertThatThrownBy(() -> Application.submit(PROJECT, BACKEND, 100L, blank, T1))
                        .isInstanceOf(ApplyException.class)
                        .hasFieldOrPropertyWithValue("errorCode", ApplyErrorCode.INVALID_MOTIVATION);
            }
        }
    }

    @Nested @DisplayName("역할 소속 검사 (#57 리뷰)")
    class RoleOwnership {
        @Test @DisplayName("다른 프로젝트의 역할로 지원하면 ROLE_NOT_IN_PROJECT")
        void submitWithOtherProjectRole() {
            assertThatThrownBy(() -> Application.submit(PROJECT, OTHER_PROJECT_ROLE, 100L, "동기", T1))
                    .isInstanceOf(ApplyException.class)
                    .hasFieldOrPropertyWithValue("errorCode", ApplyErrorCode.ROLE_NOT_IN_PROJECT);
        }

        @Test @DisplayName("재지원 때도 같은 검사를 한다")
        void reapplyWithOtherProjectRole() {
            Application a = pending();
            a.cancel();
            assertThatThrownBy(() -> a.reapply(OTHER_PROJECT_ROLE, "다시", T2))
                    .isInstanceOf(ApplyException.class)
                    .hasFieldOrPropertyWithValue("errorCode", ApplyErrorCode.ROLE_NOT_IN_PROJECT);
            assertThat(a.getRole()).isSameAs(BACKEND);
        }
    }

    @Nested @DisplayName("허용된 상태 전이")
    class AllowedTransitions {
        @Test @DisplayName("PENDING → 취소 → CANCELED")
        void cancel() { // 테스트의 기본 모양인 준비(given) → 실행(when) → 확인(then) 3단계.
            Application a = pending();
            a.cancel();
            assertThat(a.getStatus()).isEqualTo(ApplicationStatus.CANCELED);
        }

        @Test @DisplayName("PENDING → 승인 → APPROVED")
        void approve() {
            Application a = pending();
            a.approve();
            assertThat(a.getStatus()).isEqualTo(ApplicationStatus.APPROVED);
        }

        @Test @DisplayName("PENDING → 거절 → REJECTED")
        void reject() {
            Application a = pending();
            a.reject();
            assertThat(a.getStatus()).isEqualTo(ApplicationStatus.REJECTED);
        }

        @Test @DisplayName("CANCELED → 재지원 → PENDING, 역할·동기·지원일은 새 값으로 덮어씀")
        void reapply() {    // 바뀌어야 하는 것과 안 바뀌어야 하는 것을 둘 다 확인.
            Application a = pending();
            a.cancel();

            a.reapply(FRONTEND, "프론트로 다시 지원합니다", T2);

            assertThat(a.getStatus()).isEqualTo(ApplicationStatus.PENDING);
            assertThat(a.getRole()).isSameAs(FRONTEND);
            assertThat(a.getMotivation()).isEqualTo("프론트로 다시 지원합니다");
            assertThat(a.getAppliedAt()).isEqualTo(T2); // 지원일이 새로 찍혀 정렬 순서 이득 없음
            assertThat(a.getProject()).isSameAs(PROJECT);   // 프로젝트·지원자는 안 바뀜
            assertThat(a.getApplicantId()).isEqualTo(100L);
        }

        @Test @DisplayName("재지원도 동기 검증을 한다: 501자면 예외, 상태는 CANCELED 그대로")
        void reapplyValidates() {
            Application a = pending();
            a.cancel();
            assertThatThrownBy(() -> a.reapply(FRONTEND, "가".repeat(501), T2)).isInstanceOf(ApplyException.class);
            assertThat(a.getStatus()).isEqualTo(ApplicationStatus.CANCELED);
            assertThat(a.getRole()).isSameAs(BACKEND); // 검증이 끝나기 전엔 아무 필드도 안 바뀜
            assertThat(a.getAppliedAt()).isEqualTo(T1);
        }
    }

    /**
     * 상태 4개 × 동작 4개 = 16칸 중 허용된 4칸을 뺀 12칸이 전부 예외인지 확인.
     * 상태 전이 표에서 "그 외 전부 409"에 해당.
     */
    @Nested @DisplayName("잘못된 상태 전이는 예외, 상태는 그대로")
    class InvalidTransitions {

        static Stream<Arguments> invalid() {
            Consumer<Application> cancel = Application::cancel;
            Consumer<Application> approve = Application::approve;
            Consumer<Application> reject = Application::reject;
            Consumer<Application> reapply = a -> a.reapply(FRONTEND, "다시", T2);
            return Stream.of(
                    // PENDING에서 재지원 = 이미 검토 중인데 또 지원 (서비스에서는 중복 지원 409)
                    Arguments.of(ApplicationStatus.PENDING, "reapply", reapply),
                    // 승인된 뒤에는 아무것도 못 함 (나가기는 '팀 탈퇴', MVP 제외)
                    Arguments.of(ApplicationStatus.APPROVED, "cancel", cancel),
                    Arguments.of(ApplicationStatus.APPROVED, "approve", approve),
                    Arguments.of(ApplicationStatus.APPROVED, "reject", reject),
                    Arguments.of(ApplicationStatus.APPROVED, "reapply", reapply),
                    // 거절된 뒤에도 아무것도 못 함 (거절 후 재지원 불가)
                    Arguments.of(ApplicationStatus.REJECTED, "cancel", cancel),
                    Arguments.of(ApplicationStatus.REJECTED, "approve", approve),
                    Arguments.of(ApplicationStatus.REJECTED, "reject", reject),
                    Arguments.of(ApplicationStatus.REJECTED, "reapply", reapply),
                    // 취소된 지원서는 재지원만 가능 (예: 새로고침 안 한 팀장이 승인 → 409)
                    Arguments.of(ApplicationStatus.CANCELED, "cancel", cancel),
                    Arguments.of(ApplicationStatus.CANCELED, "approve", approve),
                    Arguments.of(ApplicationStatus.CANCELED, "reject", reject)
            );
        }

        @ParameterizedTest(name = "{0} 상태에서 {1} → 예외")
        @MethodSource("invalid")
        void throwsAndKeepsStatus(ApplicationStatus from, String action, Consumer<Application> act) {
            Application a = inStatus(from);

            assertThatThrownBy(() -> act.accept(a))
                    .isInstanceOf(InvalidApplicationStateException.class)
                    .satisfies(e -> {
                        InvalidApplicationStateException ex = (InvalidApplicationStateException) e;
                        assertThat(ex.getCurrentStatus()).isEqualTo(from);
                        assertThat(ex.getAction()).isEqualTo(action);
                    });
            assertThat(a.getStatus()).isEqualTo(from); // 실패하면 상태가 바뀌면 안 됨
        }
    }
}
