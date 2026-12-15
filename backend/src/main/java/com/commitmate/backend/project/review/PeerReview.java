package com.commitmate.backend.project.review;

import com.commitmate.backend.common.BaseEntity;
import com.commitmate.backend.project.Project;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/**
 * 팀원 평가 한 건 (B-8, 상세 설계 4장·6장).
 *
 * <ul>
 *   <li>(project, reviewer, reviewee) 유니크: 한 프로젝트에서 같은 사람을 두 번 평가할 수 없다.
 *       서비스가 먼저 검사하지만, 같은 평가가 동시에 두 번 들어오면 이 제약이 마지막으로 막는다.</li>
 *   <li>제출 후 수정·삭제할 수 없다 → setter와 수정 메서드가 없다.</li>
 *   <li>키워드는 값 목록이라 @ElementCollection으로 둔다 (peer_review_praise, peer_review_regret 표).</li>
 * </ul>
 */
@Entity
@Table(name = "peer_review",
        uniqueConstraints = @UniqueConstraint(
                name = PeerReview.UNIQUE_REVIEW,
                columnNames = {"project_id", "reviewer_id", "reviewee_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PeerReview extends BaseEntity {

    /** 유니크 제약 이름. 동시에 같은 평가가 들어와 제약에 걸렸는지 서비스가 이 이름으로 구분한다 */
    public static final String UNIQUE_REVIEW = "uk_peer_review_project_reviewer_reviewee";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;

    // TeamMember·Application과 같이 회원은 번호로 둔다 (User 연관관계로 바꿀 때 같이 바꿈)
    @Column(name = "reviewer_id", nullable = false)
    private Long reviewerId;

    @Column(name = "reviewee_id", nullable = false)
    private Long revieweeId;

    @ElementCollection
    @CollectionTable(name = "peer_review_praise", joinColumns = @JoinColumn(name = "review_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "keyword", nullable = false, length = 30)
    private Set<PraiseKeyword> praises = new HashSet<>();

    @ElementCollection
    @CollectionTable(name = "peer_review_regret", joinColumns = @JoinColumn(name = "review_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "keyword", nullable = false, length = 30)
    private Set<RegretKeyword> regrets = new HashSet<>();

    /** 이 평가가 바꾼 온도. 나중에 "왜 이 온도인지" 다시 계산해 볼 수 있게 같이 남긴다 */
    @Column(nullable = false, precision = 3, scale = 1)
    private BigDecimal delta;

    private PeerReview(Project project, Long reviewerId, Long revieweeId,
                       Set<PraiseKeyword> praises, Set<RegretKeyword> regrets) {
        this.project = Objects.requireNonNull(project, "project");
        this.reviewerId = Objects.requireNonNull(reviewerId, "reviewerId");
        this.revieweeId = Objects.requireNonNull(revieweeId, "revieweeId");
        this.praises = praises.isEmpty() ? new HashSet<>() : new HashSet<>(EnumSet.copyOf(praises));
        this.regrets = regrets.isEmpty() ? new HashSet<>() : new HashSet<>(EnumSet.copyOf(regrets));
        this.delta = ReviewRules.delta(this.praises, this.regrets);
    }

    /**
     * 평가를 만든다. 내용 규칙은 여기서 검사한다 (팀원인지·기간 같은 상황 규칙은 ReviewService).
     * <ul>
     *   <li>자기 자신 평가: 400 REVIEW_004</li>
     *   <li>키워드 0개: 400 REVIEW_005</li>
     *   <li>칭찬·아쉬움이 각각 3개 초과: 400 REVIEW_006</li>
     * </ul>
     */
    public static PeerReview write(Project project, Long reviewerId, Long revieweeId,
                                   Set<PraiseKeyword> praises, Set<RegretKeyword> regrets) {
        Set<PraiseKeyword> p = praises == null ? Set.of() : praises;
        Set<RegretKeyword> r = regrets == null ? Set.of() : regrets;
        if (Objects.equals(reviewerId, revieweeId)) {
            throw new ReviewException(ReviewErrorCode.SELF_REVIEW);
        }
        if (p.isEmpty() && r.isEmpty()) {
            throw new ReviewException(ReviewErrorCode.NO_KEYWORD);
        }
        if (p.size() > ReviewRules.MAX_PRAISES || r.size() > ReviewRules.MAX_REGRETS) {
            throw new ReviewException(ReviewErrorCode.TOO_MANY_KEYWORDS);
        }
        return new PeerReview(project, reviewerId, revieweeId, p, r);
    }
}
