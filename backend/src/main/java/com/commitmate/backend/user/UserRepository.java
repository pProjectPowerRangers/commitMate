package com.commitmate.backend.user;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.EntityGraph;

import java.math.BigDecimal;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    boolean existsByEmail(String email);          // 가입할 때 이메일 중복 확인

    Optional<User> findByEmail(String email);// 로그인할 때 이메일로 찾기

    /**
     * 같은 회원으로 동시에 들어온 요청은 앞 요청의 트랜잭션이 끝날 때까지 여기서 기다린다.
     * 로그인할 때 재발급권 행이 두 번 만들어지는 걸 막는다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM User u WHERE u.id = :id")
    Optional<User> findByIdForUpdate(@Param("id") Long id);

    /**
     * 프로필 조회용: 회원 + 보유 기술(skills) + 기술 이름(skills.skill)을 쿼리 한 번에 가져온다.
     * 이게 없으면 기술 개수만큼 "기술 이름 SELECT"가 따로 나간다 (N+1).
     * 시간대·관심 분야는 화면에서 꺼낼 때 한 번씩 더 나간다 (합쳐서 3번).
     */
    @EntityGraph(attributePaths = {"skills", "skills.skill"})
    Optional<User> findWithSkillsById(Long id);

    /**
     * 협업 온도를 DB에서 더한다 (B-8). 0~99를 넘으면 끝값으로 자른다. reviewAdded가 1이면 받은 평가 수도 +1.
     *
     * <p>엔티티 값을 읽어서 더한 뒤 저장하면, 두 평가가 동시에 들어올 때 둘 다 같은 옛 값을 읽어서 하나가 사라진다.
     * UPDATE ... SET temperature = temperature + ? 는 DB가 행 잠금을 잡고 차례로 더해서 그런 일이 없다.
     * flushAutomatically: 같은 트랜잭션에서 바꾼 엔티티(예: 프로젝트 완료)를 먼저 DB에 반영한 뒤 실행한다.
     *
     * <p>주의: 벌크 UPDATE라 영속성 컨텍스트를 거치지 않는다. 같은 트랜잭션에서 이 호출 전에 읽어 둔 User 엔티티는
     * 옛 온도를 들고 있다 (지금 호출하는 곳—평가 저장, 프로젝트 완료—은 그 뒤에 User를 읽지 않아서 괜찮음).
     * 호출 뒤에 같은 트랜잭션에서 온도를 읽어야 하면 다시 조회하기 전에 EntityManager.refresh/clear를 할 것.
     * clearAutomatically를 켜지 않은 이유: 켜면 완료 처리 중인 Project 엔티티까지 떨어져 나간다.
     * User 저장이 이 값을 되돌리지 않는 건 User의 @DynamicUpdate 덕분이다.
     *
     * @return 바뀐 행 수 (회원이 없으면 0)
     */
    @Modifying(flushAutomatically = true)
    @Query("""
            update User u set
                u.temperature = case
                    when u.temperature + :delta > :max then :max
                    when u.temperature + :delta < :min then :min
                    else u.temperature + :delta end,
                u.reviewCount = u.reviewCount + :reviewAdded
            where u.id = :id
            """)
    int addTemperature(@Param("id") Long id, @Param("delta") BigDecimal delta, @Param("reviewAdded") int reviewAdded,
                       @Param("min") BigDecimal min, @Param("max") BigDecimal max);
}