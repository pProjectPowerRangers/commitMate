package com.commitmate.backend.project;

import com.commitmate.backend.project.dto.ProjectSearchCondition;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** QueryDSL로 구현하는 조회 (구현: ProjectRepositoryCustomImpl) */
public interface ProjectRepositoryCustom {

    /** 조건에 맞는 프로젝트를 최신 등록순으로 페이징해서 찾는다 */
    Page<Project> search(ProjectSearchCondition condition, Pageable pageable);
}
