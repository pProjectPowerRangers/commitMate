package com.commitmate.backend.project;

import com.commitmate.backend.project.dto.ProjectSearchCondition;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.LocalDateTime;
import java.util.List;

/** QueryDSL로 구현하는 조회 (구현: ProjectRepositoryCustomImpl) */
public interface ProjectRepositoryCustom {

    /** 조건에 맞는 프로젝트를 최신 등록순으로 페이징해서 찾는다 (상단 고정 없음) */
    default Page<Project> search(ProjectSearchCondition condition, Pageable pageable) {
        return search(condition, pageable, List.of());
    }

    /**
     * 조건에 맞는 프로젝트를 페이징해서 찾는다 (B-9).
     * pinnedIds에 있는 프로젝트를 그 순서대로 맨 위에 두고, 나머지는 최신 등록순.
     * pinnedIds는 {@link #findBoostPinnedIds}로 구한다.
     */
    Page<Project> search(ProjectSearchCondition condition, Pageable pageable, List<Long> pinnedIds);

    /**
     * 같은 조건 안에서 목록 맨 위에 고정할 부스트 공고 번호를 고정 순서대로 돌려준다 (B-9, PRD 07장).
     * boostedUntil이 now보다 뒤이고 모집 중인 공고 중 결제가 먼저 끝난 순서(boostedAt)로 최대 {@link Project#MAX_BOOST_PINNED}개.
     */
    List<Long> findBoostPinnedIds(ProjectSearchCondition condition, LocalDateTime now);
}
