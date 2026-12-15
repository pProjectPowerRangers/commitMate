package com.commitmate.backend.project.review;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface PeerReviewRepository extends JpaRepository<PeerReview, Long> {

    boolean existsByProject_IdAndReviewerIdAndRevieweeId(Long projectId, Long reviewerId, Long revieweeId);

    /** 이 프로젝트에서 내가 이미 평가한 사람들 (평가 대상 목록의 "평가 완료" 표시) */
    @Query("select r.revieweeId from PeerReview r where r.project.id = :projectId and r.reviewerId = :reviewerId")
    List<Long> findRevieweeIds(@Param("projectId") Long projectId, @Param("reviewerId") Long reviewerId);

    /** 여러 프로젝트에서 내가 남긴 평가 (프로젝트 id, 평가받은 사람 id). 마이페이지 "평가할 팀원" 계산용 */
    @Query("select r.project.id, r.revieweeId from PeerReview r where r.project.id in :projectIds and r.reviewerId = :reviewerId")
    List<Object[]> findReviewedPairs(@Param("projectIds") Collection<Long> projectIds, @Param("reviewerId") Long reviewerId);

    /** 받은 칭찬 키워드별 횟수, 많은 순 (같으면 키워드 이름순 → 결과가 매번 같다) */
    @Query("""
            select p, count(r) from PeerReview r join r.praises p
            where r.revieweeId = :userId
            group by p
            order by count(r) desc, p
            """)
    List<Object[]> countPraises(@Param("userId") Long userId);

    /** 받은 아쉬움 키워드별 횟수 (본인에게만 보여 줌) */
    @Query("""
            select g, count(r) from PeerReview r join r.regrets g
            where r.revieweeId = :userId
            group by g
            order by count(r) desc, g
            """)
    List<Object[]> countRegrets(@Param("userId") Long userId);
}
