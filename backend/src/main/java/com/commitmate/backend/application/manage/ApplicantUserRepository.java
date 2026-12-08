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
 */
interface ApplicantUserRepository extends Repository<User, Long> {

    @EntityGraph(attributePaths = {"skills", "skills.skill", "timeSlots"})
    List<User> findWithSkillsByIdIn(Collection<Long> ids);
}
