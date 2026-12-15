package com.commitmate.backend.project.review;

import com.commitmate.backend.common.JpaAuditingConfig;
import com.commitmate.backend.global.config.PasswordConfig;
import com.commitmate.backend.global.config.TimeConfig;
import com.commitmate.backend.project.Project;
import com.commitmate.backend.project.ProjectRepository;
import com.commitmate.backend.project.ProjectStatus;
import com.commitmate.backend.project.review.dto.ReviewRequestResponse;
import com.commitmate.backend.skill.SkillDataInitializer;
import com.commitmate.backend.skill.SkillService;
import com.commitmate.backend.team.TeamService;
import com.commitmate.backend.user.User;
import com.commitmate.backend.user.UserDataInitializer;
import com.commitmate.backend.user.UserRepository;
import com.commitmate.backend.user.UserService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/**
 * 협업 온도 시드 (B-8). 테스트 컨텍스트가 뜰 때 기술 → 사용자 → 협업 온도 시드가 차례로 이미 한 번 돈다.
 * 숫자는 ReviewDataInitializer 주석의 표와 같아야 한다.
 */
@DataJpaTest
@Import({JpaAuditingConfig.class, TimeConfig.class, PasswordConfig.class,
        SkillDataInitializer.class, UserDataInitializer.class, ReviewDataInitializer.class,
        ReviewService.class, CollabTemperatureService.class, TeamService.class, UserService.class, SkillService.class})
@DisplayName("협업 온도 시드 (B-8)")
class ReviewDataInitializerTest {

    @Autowired EntityManager em;
    @Autowired UserRepository userRepository;
    @Autowired ProjectRepository projectRepository;
    @Autowired PeerReviewRepository reviewRepository;
    @Autowired ReviewService reviewService;
    @Autowired ReviewDataInitializer initializer;

    User user(String id) {
        return userRepository.findByEmail(id + ReviewDataInitializer.EMAIL_DOMAIN).orElseThrow();
    }

    Project project(String title) {
        return projectRepository.findAll().stream().filter(p -> p.getTitle().equals(title)).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("완료 프로젝트 평가 5건: 황태준 37.3℃(3건) · 도우주 37.0℃(1건) · 김민서 36.6℃ · 이준호 36.7℃")
    void temperatures() {
        em.clear();   // 온도는 DB UPDATE로 바뀌어서 다시 읽는다

        assertThat(reviewRepository.count()).isEqualTo(5);
        assertThat(user("demo-b").getTemperature()).isEqualByComparingTo("37.3");
        assertThat(user("demo-b").getReviewCount()).isEqualTo(3);
        assertThat(user("demo-a").getTemperature()).isEqualByComparingTo("37.0");
        assertThat(user("demo-a").getReviewCount()).isEqualTo(1);
        assertThat(user("user01").getTemperature()).isEqualByComparingTo("36.6");
        assertThat(user("user02").getTemperature()).isEqualByComparingTo("36.7");
        assertThat(user("demo-leader").getTemperature()).isEqualByComparingTo("36.5");   // 시연 팀장은 건드리지 않음
    }

    @Test
    @DisplayName("도우주는 아직 평가할 팀원 2명이 남아 있고, 진행 중 프로젝트는 완료 처리 시연용으로 남아 있다")
    void demoReady() {
        Project completed = project(ReviewDataInitializer.COMPLETED_TITLE);
        Project inProgress = project(ReviewDataInitializer.IN_PROGRESS_TITLE);

        assertThat(completed.getStatus()).isEqualTo(ProjectStatus.COMPLETED);
        assertThat(inProgress.getStatus()).isEqualTo(ProjectStatus.IN_PROGRESS);
        assertThat(reviewService.requests(user("demo-a").getId()))
                .extracting(ReviewRequestResponse::projectId, ReviewRequestResponse::remaining)
                .containsExactly(tuple(completed.getId(), 2));
    }

    @Test
    @DisplayName("다시 돌려도 두 번 들어가지 않는다")
    void idempotent() {
        long projects = projectRepository.count();

        initializer.run(new DefaultApplicationArguments());

        assertThat(reviewRepository.count()).isEqualTo(5);
        assertThat(projectRepository.count()).isEqualTo(projects);
    }
}
