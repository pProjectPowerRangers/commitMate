package com.commitmate.backend.project;

import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.skill.Skill;
import com.commitmate.backend.skill.SkillCategory;
import com.commitmate.backend.skill.SkillFixture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

/**
 * B-6 Project 도메인 규칙: 수정(기본 정보·기술·역할)과 상태 변경. DB 없이 돈다.
 *
 * <p>프로젝트: 팀장(BACKEND) 포함 BACKEND 2자리 → 1/2, FRONTEND 1자리 → 0/1.
 * 요구 기술: 1번 필수 레벨 2, 2번 우대 레벨 1.
 */
@DisplayName("프로젝트 수정·상태 변경 규칙 (B-6)")
class ProjectChangeTest {

    private static final LocalDate DEADLINE = LocalDate.of(2026, 12, 20);
    private static final Set<TimeSlot> SLOTS = Set.of(TimeSlot.WEEKEND);
    private static final Set<ProjectField> FIELDS = Set.of(ProjectField.WEB);
    /** 1~5번 기술. 서비스가 SkillService로 찾아서 replaceSkills에 넘겨주는 Map 역할 */
    private static final Map<Long, Skill> SKILLS = LongStream.rangeClosed(1, 5).boxed()
            .collect(Collectors.toMap(Function.identity(), SkillFixture::withId));

    Project project;

    @BeforeEach
    void setUp() {
        project = Project.builder()
                .leaderId(1L)
                .title("CommitMate")
                .description("팀 빌딩 서비스")
                .fields(FIELDS)
                .deadline(DEADLINE)
                .startDate(DEADLINE.plusDays(1))
                .endDate(DEADLINE.plusDays(30))
                .weeklyHours(10)
                .timeSlots(SLOTS)
                .build();
        project.addRole(SkillCategory.BACKEND, 2);
        project.addRole(SkillCategory.FRONTEND, 1);
        project.addSkill(SKILLS.get(1L), true, 2);
        project.addSkill(SKILLS.get(2L), false, 1);
        project.assignLeaderRole(SkillCategory.BACKEND);
    }

    private static ProjectRole.Spec role(SkillCategory role, int capacity) {
        return new ProjectRole.Spec(role, capacity);
    }

    private static ProjectSkill.Spec skill(long id, boolean required, int level) {
        return new ProjectSkill.Spec(id, required, level);
    }

    private void replaceSkills(List<ProjectSkill.Spec> specs) {
        project.replaceSkills(specs, SKILLS);
    }

    private void updateBasic(LocalDate deadline, LocalDate start, LocalDate end) {
        project.update("새 제목 ", " 새 설명", Set.of(ProjectField.AI), deadline, start, end, 5, Set.of(TimeSlot.WEEKDAY_DAY));
    }

    @Nested @DisplayName("기본 정보 수정")
    class Update {

        @Test @DisplayName("성공: 값이 바뀌고 제목·설명 앞뒤 공백은 잘린다")
        void success() {
            updateBasic(DEADLINE.plusDays(3), DEADLINE.plusDays(5), DEADLINE.plusDays(40));

            assertThat(project.getTitle()).isEqualTo("새 제목");
            assertThat(project.getDescription()).isEqualTo("새 설명");
            assertThat(project.getFields()).containsExactly(ProjectField.AI);
            assertThat(project.getDeadline()).isEqualTo(DEADLINE.plusDays(3));
            assertThat(project.getWeeklyHours()).isEqualTo(5);
            assertThat(project.getTimeSlots()).containsExactly(TimeSlot.WEEKDAY_DAY);
        }

        @Test @DisplayName("날짜 순서는 등록 때와 같이 검사한다 → PROJECT_003")
        void dates() {
            assertThatThrownBy(() -> updateBasic(DEADLINE, DEADLINE.plusDays(5), DEADLINE.plusDays(4)))
                    .extracting("errorCode").isEqualTo(ProjectErrorCode.END_BEFORE_START);
        }

        @Test @DisplayName("모집 중이 아니면 → PROJECT_011 (기술·역할 수정도 같음)")
        void notRecruiting() {
            project.close();

            assertThatThrownBy(() -> updateBasic(DEADLINE, DEADLINE.plusDays(1), DEADLINE.plusDays(2)))
                    .extracting("errorCode").isEqualTo(ProjectErrorCode.NOT_RECRUITING);
            assertThatThrownBy(() -> replaceSkills(List.of(skill(1L, true, 2))))
                    .extracting("errorCode").isEqualTo(ProjectErrorCode.NOT_RECRUITING);
            assertThatThrownBy(() -> project.replaceRoles(List.of(role(SkillCategory.BACKEND, 2)), r -> false))
                    .extracting("errorCode").isEqualTo(ProjectErrorCode.NOT_RECRUITING);
        }
    }

    @Nested @DisplayName("요구 기술 수정")
    class Skills {

        @Test @DisplayName("없어진 기술은 지우고, 남은 기술은 값만 바꾸고, 새 기술은 추가한다")
        void replace() {
            replaceSkills(List.of(skill(1L, true, 4), skill(3L, false, 2)));

            assertThat(project.getSkills())
                    .extracting(ProjectSkill::getSkillId, ProjectSkill::isRequired, ProjectSkill::getRequiredLevel)
                    .containsExactlyInAnyOrder(tuple(1L, true, 4), tuple(3L, false, 2));
        }

        @Test @DisplayName("같은 기술 두 번 → PROJECT_006")
        void duplicate() {
            assertThatThrownBy(() -> replaceSkills(List.of(skill(1L, true, 2), skill(1L, false, 1))))
                    .extracting("errorCode").isEqualTo(ProjectErrorCode.DUPLICATE_SKILL);
        }

        @Test @DisplayName("필수 기술이 하나도 없으면 → PROJECT_010")
        void noMandatory() {
            assertThatThrownBy(() -> replaceSkills(List.of(skill(2L, false, 1))))
                    .extracting("errorCode").isEqualTo(ProjectErrorCode.NO_MANDATORY_SKILL);
        }

        @Test @DisplayName("요구 레벨 범위 밖 → PROJECT_009")
        void level() {
            assertThatThrownBy(() -> replaceSkills(List.of(skill(1L, true, 5))))
                    .extracting("errorCode").isEqualTo(ProjectErrorCode.INVALID_REQUIRED_LEVEL);
        }
    }

    @Nested @DisplayName("모집 역할 수정")
    class Roles {

        @Test @DisplayName("정원 변경·역할 추가·빈 역할 삭제가 한 번에 된다")
        void replace() {
            project.replaceRoles(List.of(role(SkillCategory.BACKEND, 3), role(SkillCategory.UI_UX, 1)), r -> false);

            assertThat(project.getRoles())
                    .extracting(ProjectRole::getRole, ProjectRole::getCapacity, ProjectRole::getFilled)
                    .containsExactlyInAnyOrder(
                            tuple(SkillCategory.BACKEND, 3, 1),     // 팀장 1명은 그대로
                            tuple(SkillCategory.UI_UX, 1, 0));    // FRONTEND는 빠짐
        }

        @Test @DisplayName("정원을 충원 수 아래로 → PROJECT_015")
        void belowFilled() {
            project.findRole(SkillCategory.BACKEND).orElseThrow().increaseFilled();     // BACKEND 2/2

            assertThatThrownBy(() -> project.replaceRoles(
                    List.of(role(SkillCategory.BACKEND, 1), role(SkillCategory.FRONTEND, 1)), r -> false))
                    .extracting("errorCode").isEqualTo(ProjectErrorCode.CAPACITY_BELOW_FILLED);
        }

        @Test @DisplayName("충원된 사람이 있는 역할(팀장 역할 포함) 삭제 → PROJECT_016")
        void removeFilledRole() {
            assertThatThrownBy(() -> project.replaceRoles(List.of(role(SkillCategory.FRONTEND, 1)), r -> false))
                    .extracting("errorCode").isEqualTo(ProjectErrorCode.ROLE_IN_USE);
        }

        @Test @DisplayName("지원서가 있는 역할 삭제 → PROJECT_016, 아무것도 안 바뀐다")
        void removeRoleWithApplications() {
            assertThatThrownBy(() -> project.replaceRoles(
                    List.of(role(SkillCategory.BACKEND, 5)), r -> r.getRole() == SkillCategory.FRONTEND))
                    .extracting("errorCode").isEqualTo(ProjectErrorCode.ROLE_IN_USE);

            assertThat(project.getRoles()).extracting(ProjectRole::getRole, ProjectRole::getCapacity)
                    .containsExactlyInAnyOrder(tuple(SkillCategory.BACKEND, 2), tuple(SkillCategory.FRONTEND, 1));
        }

        @Test @DisplayName("같은 역할 두 번 → PROJECT_005")
        void duplicate() {
            assertThatThrownBy(() -> project.replaceRoles(
                    List.of(role(SkillCategory.BACKEND, 2), role(SkillCategory.BACKEND, 3)), r -> false))
                    .extracting("errorCode").isEqualTo(ProjectErrorCode.DUPLICATE_ROLE);
        }
    }

    @Nested @DisplayName("상태 변경: RECRUITING → CLOSED → IN_PROGRESS → COMPLETED")
    class Status {

        @Test @DisplayName("순서대로 바꾸면 되고, 완료 시각이 남는다")
        void inOrder() {
            LocalDateTime now = LocalDateTime.of(2027, 1, 31, 18, 0);

            project.close();
            project.start();
            project.complete(now);

            assertThat(project.getStatus()).isEqualTo(ProjectStatus.COMPLETED);
            assertThat(project.getCompletedAt()).isEqualTo(now);
        }

        @Test @DisplayName("모집 중에 바로 시작 → PROJECT_014")
        void startWhileRecruiting() {
            assertThatThrownBy(project::start)
                    .extracting("errorCode").isEqualTo(ProjectErrorCode.INVALID_STATUS_TRANSITION);
        }

        @Test @DisplayName("진행 중이 아닌데 완료 → PROJECT_014")
        void completeWhileClosed() {
            project.close();

            assertThatThrownBy(() -> project.complete(LocalDateTime.now()))
                    .extracting("errorCode").isEqualTo(ProjectErrorCode.INVALID_STATUS_TRANSITION);
        }

        @Test @DisplayName("마감일 당일까지는 안 지난 것, 다음 날부터 지난 것")
        void deadlinePassed() {
            assertThat(project.isDeadlinePassed(DEADLINE)).isFalse();
            assertThat(project.isDeadlinePassed(DEADLINE.plusDays(1))).isTrue();
        }
    }
}
