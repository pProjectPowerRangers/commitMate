package com.commitmate.backend.project;

import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.skill.SkillCategory;
import com.commitmate.backend.skill.SkillFixture;
import com.commitmate.backend.matching.TimeSlot;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Project 도메인 규칙 단위 테스트 (DB 없이 돈다) */
class ProjectTest {

    private static final LocalDate DEADLINE = LocalDate.of(2026, 12, 10);
    private static final LocalDate START = LocalDate.of(2026, 12, 14);
    private static final LocalDate END = LocalDate.of(2027, 1, 31);

    private static Project.ProjectBuilder validProject() {
        return Project.builder()
                .leaderId(1L)
                .title("CommitMate")
                .description("팀 빌딩 서비스")
                .fields(Set.of(ProjectField.WEB, ProjectField.AI))
                .deadline(DEADLINE)
                .startDate(START)
                .endDate(END)
                .weeklyHours(10)
                .timeSlots(Set.of(TimeSlot.WEEKDAY_EVENING));
    }

    @Test
    @DisplayName("새 프로젝트는 모집 중 상태로 만들어진다")
    void createdAsRecruiting() {
        Project project = validProject().build();

        assertThat(project.getStatus()).isEqualTo(ProjectStatus.RECRUITING);
    }

    @Nested
    @DisplayName("분야 개수")
    class Fields {

        @Test
        @DisplayName("0개면 PROJECT_002")
        void zero() {
            assertThatThrownBy(() -> validProject().fields(Set.of()).build())
                    .isInstanceOf(ProjectException.class)
                    .extracting("errorCode").isEqualTo(ProjectErrorCode.INVALID_FIELD_COUNT);
        }

        @Test
        @DisplayName("4개면 PROJECT_002")
        void four() {
            Set<ProjectField> four = Set.of(ProjectField.WEB, ProjectField.AI, ProjectField.DATA, ProjectField.GAME);

            assertThatThrownBy(() -> validProject().fields(four).build())
                    .extracting("errorCode").isEqualTo(ProjectErrorCode.INVALID_FIELD_COUNT);
        }

        @Test
        @DisplayName("3개는 된다")
        void three() {
            Set<ProjectField> three = Set.of(ProjectField.WEB, ProjectField.AI, ProjectField.DATA);

            assertThat(validProject().fields(three).build().getFields()).hasSize(3);
        }
    }

    @Nested
    @DisplayName("날짜 순서: 모집 마감일 ≤ 시작일 ≤ 종료일")
    class Dates {

        @Test
        @DisplayName("종료일이 시작일보다 앞이면 PROJECT_003")
        void endBeforeStart() {
            assertThatThrownBy(() -> validProject().endDate(START.minusDays(1)).build())
                    .extracting("errorCode").isEqualTo(ProjectErrorCode.END_BEFORE_START);
        }

        @Test
        @DisplayName("시작일이 모집 마감일보다 앞이면 PROJECT_004")
        void startBeforeDeadline() {
            assertThatThrownBy(() -> validProject().startDate(DEADLINE.minusDays(1)).build())
                    .extracting("errorCode").isEqualTo(ProjectErrorCode.START_BEFORE_DEADLINE);
        }

        @Test
        @DisplayName("같은 날은 허용한다")
        void sameDay() {
            Project project = validProject().deadline(START).endDate(START).build();

            assertThat(project.getStartDate()).isEqualTo(project.getEndDate());
        }
    }

    @Nested
    @DisplayName("모집 역할과 팀장")
    class Roles {

        @Test
        @DisplayName("같은 역할을 두 번 넣으면 PROJECT_005")
        void duplicateRole() {
            Project project = validProject().build();
            project.addRole(SkillCategory.BACKEND, 2);

            assertThatThrownBy(() -> project.addRole(SkillCategory.BACKEND, 1))
                    .extracting("errorCode").isEqualTo(ProjectErrorCode.DUPLICATE_ROLE);
        }

        @Test
        @DisplayName("같은 기술을 두 번 넣으면 PROJECT_006")
        void duplicateSkill() {
            Project project = validProject().build();
            project.addSkill(SkillFixture.withId(10L), true, 2);

            assertThatThrownBy(() -> project.addSkill(SkillFixture.withId(10L), false, 3))
                    .extracting("errorCode").isEqualTo(ProjectErrorCode.DUPLICATE_SKILL);
        }

        @Test
        @DisplayName("우대 기술만 있으면 PROJECT_010 (PR #52 합의)")
        void noMandatorySkill() {
            Project project = validProject().build();
            project.addSkill(SkillFixture.withId(10L), false, 2);
            project.addSkill(SkillFixture.withId(11L), false, 3);

            assertThatThrownBy(project::validateHasMandatorySkill)
                    .extracting("errorCode").isEqualTo(ProjectErrorCode.NO_MANDATORY_SKILL);
        }

        @Test
        @DisplayName("필수 기술이 하나라도 있으면 통과")
        void hasMandatorySkill() {
            Project project = validProject().build();
            project.addSkill(SkillFixture.withId(10L), false, 2);
            project.addSkill(SkillFixture.withId(11L), true, 3);

            project.validateHasMandatorySkill(); // 예외 없음
        }

        @Test
        @DisplayName("팀장 역할은 그 역할의 1자리를 채운다")
        void leaderFillsOneSeat() {
            Project project = validProject().build();
            ProjectRole backend = project.addRole(SkillCategory.BACKEND, 2);

            project.assignLeaderRole(SkillCategory.BACKEND);

            assertThat(backend.getFilled()).isEqualTo(1);
            assertThat(backend.remaining()).isEqualTo(1);
        }

        @Test
        @DisplayName("모집하지 않는 역할로 팀장을 등록하면 PROJECT_007")
        void leaderRoleNotRecruited() {
            Project project = validProject().build();
            project.addRole(SkillCategory.BACKEND, 2);

            assertThatThrownBy(() -> project.assignLeaderRole(SkillCategory.FRONTEND))
                    .extracting("errorCode").isEqualTo(ProjectErrorCode.LEADER_ROLE_NOT_RECRUITED);
        }

        @Test
        @DisplayName("정원이 찬 역할을 더 채우면 PROJECT_008")
        void roleFull() {
            Project project = validProject().build();
            ProjectRole frontend = project.addRole(SkillCategory.FRONTEND, 1);
            frontend.increaseFilled();

            assertThatThrownBy(frontend::increaseFilled)
                    .extracting("errorCode").isEqualTo(ProjectErrorCode.ROLE_FULL);
        }
    }

    @Nested
    @DisplayName("모집 마감")
    class Close {

        @Test
        @DisplayName("한 역할이라도 자리가 남으면 isAllRolesFull은 false")
        void notAllFull() {
            Project project = validProject().build();
            project.addRole(SkillCategory.BACKEND, 1).increaseFilled();
            project.addRole(SkillCategory.FRONTEND, 1);

            assertThat(project.isAllRolesFull()).isFalse();
        }

        @Test
        @DisplayName("모든 역할 정원이 차면 isAllRolesFull은 true")
        void allFull() {
            Project project = validProject().build();
            project.addRole(SkillCategory.BACKEND, 1).increaseFilled();
            project.addRole(SkillCategory.FRONTEND, 1).increaseFilled();

            assertThat(project.isAllRolesFull()).isTrue();
        }

        @Test
        @DisplayName("모집 역할이 없으면 isAllRolesFull은 false")
        void noRoles() {
            assertThat(validProject().build().isAllRolesFull()).isFalse();
        }

        @Test
        @DisplayName("모집 중이면 close()로 CLOSED가 된다")
        void close() {
            Project project = validProject().build();

            project.close();

            assertThat(project.getStatus()).isEqualTo(ProjectStatus.CLOSED);
        }

        @Test
        @DisplayName("이미 마감된 프로젝트를 다시 close()하면 PROJECT_011")
        void closeTwice() {
            Project project = validProject().build();
            project.close();

            assertThatThrownBy(project::close)
                    .isInstanceOf(ProjectException.class)
                    .extracting("errorCode").isEqualTo(ProjectErrorCode.NOT_RECRUITING);
        }
    }
}
