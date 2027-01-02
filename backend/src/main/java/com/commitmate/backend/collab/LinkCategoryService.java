package com.commitmate.backend.collab;

import com.commitmate.backend.collab.dto.LinkCategoryRequest;
import com.commitmate.backend.collab.dto.LinkCategoryResponse;
import com.commitmate.backend.team.TeamService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

/** 링크 카테고리 만들기 / 이름 바꾸기 / 삭제. 링크처럼 팀원 누구나 한다. */
@Service
@RequiredArgsConstructor
@Transactional
public class LinkCategoryService {

    static final int MAX_CATEGORIES = 10;
    /** 카테고리 없는 링크를 모아 보여 주는 이름. 같은 이름을 만들면 화면에서 둘을 구별할 수 없어 막는다 */
    static final String UNCATEGORIZED = "미분류";

    private final TeamService teamService;
    private final LinkCategoryRepository categoryRepository;
    private final TeamLinkRepository linkRepository;

    public LinkCategoryResponse add(Long projectId, Long userId, LinkCategoryRequest request) {
        requireMember(projectId, userId);
        List<LinkCategory> categories = categoryRepository.findAllByProjectIdOrderByIdAsc(projectId);
        String name = request.name().strip();
        requireNewName(categories, name, null);
        if (categories.size() >= MAX_CATEGORIES) {
            throw new CollabException(CollabErrorCode.TOO_MANY_LINK_CATEGORIES);
        }
        return save(new LinkCategory(projectId, name));
    }

    public LinkCategoryResponse rename(Long projectId, Long categoryId, Long userId, LinkCategoryRequest request) {
        requireMember(projectId, userId);
        LinkCategory category = find(projectId, categoryId);
        String name = request.name().strip();
        requireNewName(categoryRepository.findAllByProjectIdOrderByIdAsc(projectId), name, categoryId);
        category.rename(name);
        return save(category);
    }

    /** 안에 있던 링크는 지우지 않고 미분류로 옮긴다 */
    public void delete(Long projectId, Long categoryId, Long userId) {
        requireMember(projectId, userId);
        LinkCategory category = find(projectId, categoryId);
        linkRepository.findAllByProjectIdOrderByIdAsc(projectId).stream()
                .filter(link -> Objects.equals(link.getCategoryId(), categoryId))
                .forEach(TeamLink::uncategorize);
        categoryRepository.delete(category);
    }

    /** 같은 이름을 동시에 만들면 유니크 제약이 막는다 → 500 대신 409 */
    private LinkCategoryResponse save(LinkCategory category) {
        try {
            return LinkCategoryResponse.from(categoryRepository.saveAndFlush(category));
        } catch (DataIntegrityViolationException sameNameRace) {
            throw new CollabException(CollabErrorCode.DUPLICATE_LINK_CATEGORY);
        }
    }

    /** MySQL의 유니크 제약처럼 대소문자가 달라도 같은 이름으로 본다 */
    private void requireNewName(List<LinkCategory> categories, String name, Long selfId) {
        boolean taken = categories.stream()
                .anyMatch(c -> !c.getId().equals(selfId) && c.getName().equalsIgnoreCase(name));
        if (taken || name.equals(UNCATEGORIZED)) {
            throw new CollabException(CollabErrorCode.DUPLICATE_LINK_CATEGORY);
        }
    }

    private LinkCategory find(Long projectId, Long categoryId) {
        return categoryRepository.findByIdAndProjectId(categoryId, projectId)
                .orElseThrow(() -> new CollabException(CollabErrorCode.LINK_CATEGORY_NOT_FOUND));
    }

    private void requireMember(Long projectId, Long userId) {
        if (!teamService.isMember(projectId, userId)) {
            throw new CollabException(CollabErrorCode.NOT_TEAM_MEMBER);
        }
    }
}
