package com.commitmate.backend.application.manage;

import com.commitmate.backend.user.User;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.repository.Repository;

import java.util.Collection;
import java.util.List;

/**
 * C-4 조회 전용: 여러 사용자의 보유 기술·가능 시간대를 쿼리 한 번에 가져온다.
 *
 * <p>A의 UserRepository를 고치지 않으려고 따로 만든 읽기 전용 창구.
 * JpaRepository가 아니라 Repository를 상속해서 save·delete 같은 메서드가 아예 없다.
 *
 * <p>@EntityGraph로 skills(UserSkill) → skill(Skill 이름) → timeSlots를 같이 fetch join 한다.
 * 없으면 지원자 수만큼 "기술 SELECT", "시간대 SELECT"가 따로 나간다 (N+1).
 * skills는 List(bag), timeSlots는 Set이라 같이 가져와도 MultipleBagFetchException이 안 난다 (bag 2개일 때만 남).
 *
 * <p>interests(관심 분야)는 일부러 여기 넣지 않았다. 컬렉션을 fetch join 할수록 결과 줄이 곱해진다
 * (기술 5 × 시간대 4 × 관심 분야 3 = 사용자 한 명에 60줄). 대신 application.yml의 default_batch_fetch_size(100)가
 * 처음 꺼낼 때 읽은 사용자들의 관심 분야를 "WHERE user_id IN (...)" 한 번으로 가져온다.
 * 지원자 목록 기준 9개 → 11개 (팀원 읽을 때 1, 지원자 읽을 때 1). 지원자 수와는 무관.
 */
interface ApplicantUserRepository extends Repository<User, Long> {

    @EntityGraph(attributePaths = {"skills", "skills.skill", "timeSlots"})
    List<User> findWithSkillsByIdIn(Collection<Long> ids);

    /** C-9: 토큰의 회원 번호가 DB에 있는지 (탈퇴 등으로 없으면 404 APPLY_013) */
    boolean existsById(Long id);
}
