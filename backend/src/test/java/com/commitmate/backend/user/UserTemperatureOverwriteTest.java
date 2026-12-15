package com.commitmate.backend.user;

import com.commitmate.backend.common.JpaAuditingConfig;
import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.skill.SkillCategory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 프로필 저장이 협업 온도를 되돌리지 않는지 (B-8, #120 리뷰).
 *
 * <p>JPA는 기본으로 엔티티를 저장할 때 모든 칸을 UPDATE한다. 그러면
 * ① 프로필 수정 트랜잭션이 User를 읽음(36.5) → ② 그 사이 평가가 addTemperature로 커밋(37.5)
 * → ③ 프로필 수정 커밋이 temperature=36.5로 덮어써서 평가가 사라진다.
 * User의 @DynamicUpdate로 바뀐 칸만 UPDATE하게 해서 막았다. @DynamicUpdate를 빼면 이 테스트가 실패한다.
 *
 * <p>@Transactional(NOT_SUPPORTED): 두 트랜잭션이 각자 커밋해야 해서 테스트 전체를 한 트랜잭션으로 묶지 않는다.
 * DB는 이 테스트만 쓰는 H2.
 */
@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:b8overwrite;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import(JpaAuditingConfig.class)
@DisplayName("프로필 저장이 협업 온도를 되돌리지 않는다 (B-8)")
class UserTemperatureOverwriteTest {

    @Autowired UserRepository userRepository;
    @Autowired PlatformTransactionManager transactionManager;

    @Test
    @DisplayName("프로필 수정 중에 평가(+1.0)가 커밋돼도, 프로필 저장 뒤 온도 37.5·평가 수 1이 남는다")
    void profileSaveKeepsTemperature() {
        TransactionTemplate outer = new TransactionTemplate(transactionManager);
        TransactionTemplate inner = new TransactionTemplate(transactionManager);
        inner.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        Long userId = outer.execute(s -> userRepository.save(new User("overwrite@test.dev", "pw", "온도")).getId());

        outer.executeWithoutResult(s -> {
            // ① 프로필 수정: User를 읽어서(36.5) 프로필 칸을 바꾼다 (아직 커밋 전)
            User user = userRepository.findById(userId).orElseThrow();
            user.updateProfile("컴퓨터공학과", 3, "안녕하세요", null, SkillCategory.BACKEND, 10,
                    Set.of(TimeSlot.WEEKEND), Set.of(ProjectField.WEB));

            // ② 그 사이 다른 트랜잭션에서 평가가 들어와 커밋됨 (DB 37.5, 평가 수 1)
            inner.executeWithoutResult(t -> userRepository.addTemperature(
                    userId, new BigDecimal("1.0"), 1, BigDecimal.ZERO, new BigDecimal("99")));

            // ③ 여기서 바깥 트랜잭션이 커밋되며 User UPDATE가 나간다
        });

        User result = userRepository.findById(userId).orElseThrow();
        assertThat(result.getTemperature()).isEqualByComparingTo("37.5");
        assertThat(result.getReviewCount()).isEqualTo(1);
        assertThat(result.getMajor()).isEqualTo("컴퓨터공학과");   // 프로필 수정도 반영됨
    }
}
