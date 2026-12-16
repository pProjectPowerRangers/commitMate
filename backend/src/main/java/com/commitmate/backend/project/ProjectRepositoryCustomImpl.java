package com.commitmate.backend.project;

import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.project.dto.ProjectSearchCondition;
import com.querydsl.core.types.OrderSpecifier;
import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.core.types.dsl.CaseBuilder;
import com.querydsl.core.types.dsl.Expressions;
import com.querydsl.core.types.dsl.NumberExpression;
import com.querydsl.jpa.JPAExpressions;
import com.querydsl.jpa.impl.JPAQuery;
import com.querydsl.jpa.impl.JPAQueryFactory;
import jakarta.persistence.EntityManager;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.support.PageableExecutionUtils;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static com.commitmate.backend.project.QProject.project;
import static com.commitmate.backend.project.QProjectSkill.projectSkill;

/**
 * 프로젝트 목록·검색 동적 쿼리 (B-2).
 *
 * <ul>
 *   <li>조건 메서드가 null을 돌려주면 QueryDSL이 그 조건을 빼고 쿼리를 만든다 → 조건 조합이 자동으로 처리된다.</li>
 *   <li>분야·기술은 1:N이라 join하면 프로젝트 행이 중복되고 페이징·count가 틀어진다.
 *       그래서 join 대신 exists 서브쿼리로 건다.</li>
 *   <li>roles·skills·fields는 여기서 fetch join 하지 않는다(컬렉션 fetch join + 페이징은 메모리 페이징이 된다).
 *       대신 default_batch_fetch_size로 IN 쿼리 한 번에 묶어 읽는다.</li>
 * </ul>
 */
public class ProjectRepositoryCustomImpl implements ProjectRepositoryCustom {

    private final JPAQueryFactory queryFactory;

    /**
     * JPAQueryFactory 빈을 주입받지 않고 EntityManager로 직접 만든다.
     * 빈 주입으로 하면 ProjectRepository를 쓰는 모든 @DataJpaTest가 JPAQueryFactory 설정을 @Import해야 하고,
     * 빠뜨리면 컨텍스트가 안 뜬다(ProjectPersistenceTest가 그렇게 깨졌음).
     */
    public ProjectRepositoryCustomImpl(EntityManager em) {
        this.queryFactory = new JPAQueryFactory(em);
    }

    /**
     * 상단 고정 공고는 별도 쿼리로 번호만 먼저 구하고(findBoostPinnedIds), 여기서는 ORDER BY CASE로 맨 앞에 둔다.
     * 목록을 두 번 나눠 붙이지 않고 쿼리 하나로 정렬하므로 offset·limit·count가 그대로 맞는다
     * (2페이지에 고정 공고가 다시 나오거나 한 페이지가 size를 넘지 않는다).
     */
    @Override
    public Page<Project> search(ProjectSearchCondition condition, Pageable pageable, List<Long> pinnedIds) {
        BooleanExpression[] where = conditions(condition);

        List<Project> content = queryFactory
                .selectFrom(project)
                .where(where)
                .orderBy(orderBy(pinnedIds))
                .offset(pageable.getOffset())
                .limit(pageable.getPageSize())
                .fetch();

        JPAQuery<Long> countQuery = queryFactory
                .select(project.count())
                .from(project)
                .where(where);

        // 첫 페이지인데 결과가 size보다 적거나 마지막 페이지면 count 쿼리를 생략한다
        return PageableExecutionUtils.getPage(content, pageable, countQuery::fetchOne);
    }

    @Override
    public List<Long> findBoostPinnedIds(ProjectSearchCondition condition, LocalDateTime now) {
        return queryFactory
                .select(project.id)
                .from(project)
                .where(conditions(condition))
                .where(project.boostedUntil.after(now),
                        project.status.eq(ProjectStatus.RECRUITING)) // 마감되면 부스트가 남아도 고정하지 않는다 (#103 합의)
                .orderBy(project.boostedAt.asc().nullsLast(), project.id.asc()) // 결제가 먼저 끝난 순서
                .limit(Project.MAX_BOOST_PINNED)
                .fetch();
    }

    /**
     * 고정 공고는 pinnedIds 순서(0, 1, 2)로, 나머지는 모두 같은 순위(pinnedIds.size())로 두고 최신순으로 정렬한다.
     * 고정 공고가 없으면 CASE 없이 최신순만.
     *
     * <p>순위 값은 바인딩 파라미터(?)가 아니라 SQL 숫자 그대로 넣는다(rankLiteral()).
     * ORDER BY의 CASE 결과가 전부 파라미터면 DB가 타입을 못 정해 실패할 수 있어서다.
     */
    private static OrderSpecifier<?>[] orderBy(List<Long> pinnedIds) {
        List<OrderSpecifier<?>> orders = new ArrayList<>();
        if (pinnedIds != null && !pinnedIds.isEmpty()) {
            CaseBuilder.Cases<Integer, NumberExpression<Integer>> rank = new CaseBuilder()
                    .when(project.id.eq(pinnedIds.get(0))).then(rankLiteral(0));
            for (int i = 1; i < pinnedIds.size(); i++) {
                rank = rank.when(project.id.eq(pinnedIds.get(i))).then(rankLiteral(i));
            }
            orders.add(rank.otherwise(rankLiteral(pinnedIds.size())).asc());
        }
        orders.add(project.createdAt.desc());
        orders.add(project.id.desc());
        return orders.toArray(OrderSpecifier[]::new);
    }

    /** 정렬 순위 숫자를 SQL 리터럴로 (0~3 고정값이라 문자열로 넣어도 안전) */
    private static NumberExpression<Integer> rankLiteral(int value) {
        return Expressions.numberTemplate(Integer.class, String.valueOf(value));
    }

    private BooleanExpression[] conditions(ProjectSearchCondition c) {
        if (c == null) {
            return new BooleanExpression[0];
        }
        return new BooleanExpression[]{
                keywordContains(c.keyword()),
                fieldIn(c.field()),
                hasAnySkill(c.skillIds()),
                recruitingOnly(c.recruiting())
        };
    }

    /**
     * 제목·설명에 keyword가 글자 그대로 들어 있으면 포함 (B-11).
     * containsIgnoreCase는 %·_를 와일드카드로 그대로 넘겨서 "100%"가 "1000"에도 걸린다.
     * 그래서 직접 이스케이프한 패턴을 만들고 LIKE ... ESCAPE '!'로 검색한다.
     */
    private BooleanExpression keywordContains(String keyword) {
        if (!StringUtils.hasText(keyword)) {
            return null;
        }
        String pattern = "%" + escapeLike(keyword.strip()) + "%";
        return project.title.likeIgnoreCase(pattern, LIKE_ESCAPE)
                .or(project.description.likeIgnoreCase(pattern, LIKE_ESCAPE));
    }

    /**
     * LIKE 이스케이프 문자. 역슬래시(\)를 쓰면 MySQL이 SQL 문자열 안의 '\'를 한 번 더 이스케이프로 읽어서
     * DB마다 동작이 달라질 수 있다. 검색어에 거의 안 나오는 '!'를 쓰고, ESCAPE를 직접 지정했으므로
     * 역슬래시는 특별한 의미 없이 글자 그대로 검색된다.
     */
    static final char LIKE_ESCAPE = '!';

    /** LIKE에서 특별한 의미가 있는 글자(이스케이프 문자 자신, %, _) 앞에 이스케이프 문자를 붙인다 */
    static String escapeLike(String keyword) {
        StringBuilder sb = new StringBuilder(keyword.length());
        for (char ch : keyword.toCharArray()) {
            if (ch == LIKE_ESCAPE || ch == '%' || ch == '_') {
                sb.append(LIKE_ESCAPE);
            }
            sb.append(ch);
        }
        return sb.toString();
    }

    /** 분야 중 하나라도 겹치면 포함 */
    private BooleanExpression fieldIn(List<ProjectField> fields) {
        if (fields == null || fields.isEmpty()) {
            return null;
        }
        return project.fields.any().in(fields);
    }

    /** 요구 기술 중 하나라도 겹치면 포함 */
    private BooleanExpression hasAnySkill(List<Long> skillIds) {
        if (skillIds == null || skillIds.isEmpty()) {
            return null;
        }
        return JPAExpressions
                .selectOne()
                .from(projectSkill)
                .where(projectSkill.project.eq(project),
                        projectSkill.skill.id.in(skillIds))   // FK 컬럼으로 비교 → skill 테이블 join 없음
                .exists();
    }

    /**
     * true일 때만 모집 중으로 거른다. false·null이면 상태 무관.
     * 마감일이 지났는데 자정 마감 작업(2주차 @Scheduled)이 아직 안 돈 프로젝트도 빼야 해서 마감일도 같이 본다.
     * 마감일 당일은 모집 중으로 본다 (#61 지원 API와 같은 기준).
     */
    private BooleanExpression recruitingOnly(Boolean recruiting) {
        if (!Boolean.TRUE.equals(recruiting)) {
            return null;
        }
        return project.status.eq(ProjectStatus.RECRUITING)
                .and(project.deadline.goe(LocalDate.now()));
    }
}
