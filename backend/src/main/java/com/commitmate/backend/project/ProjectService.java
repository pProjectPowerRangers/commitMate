package com.commitmate.backend.project;

import com.commitmate.backend.common.PageResponse;
import com.commitmate.backend.project.dto.ProjectCreateRequest;
import com.commitmate.backend.project.dto.ProjectDetailResponse;
import com.commitmate.backend.project.dto.ProjectSearchCondition;
import com.commitmate.backend.project.dto.ProjectSummaryResponse;
import com.commitmate.backend.skill.Skill;
import com.commitmate.backend.skill.SkillService;
import com.commitmate.backend.team.TeamService;
import com.commitmate.backend.team.dto.TeamMemberResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProjectService {

    private final ProjectRepository projectRepository;
    private final TeamService teamService;
    private final SkillService skillService;
    private final Clock clock;

    /**
     * 프로젝트를 등록한다.
     *
     * <p>한 트랜잭션 안에서: 프로젝트(+ 요구 기술·모집 역할 cascade) 저장 → 팀장 자리 1 채움 → 팀 생성 + 팀장 등록.
     * 중간에 하나라도 실패하면 전부 롤백되어 "팀 없는 프로젝트"가 남지 않는다.
     */
    @Transactional
    public Long create(Long leaderId, ProjectCreateRequest request) {
        Project project = Project.builder()
                .leaderId(leaderId)
                .title(request.title())
                .description(request.description())
                .fields(request.fields())
                .deadline(request.deadline())
                .startDate(request.startDate())
                .endDate(request.endDate())
                .weeklyHours(request.weeklyHours())
                .timeSlots(request.timeSlots())
                .build();

        request.roles().forEach(r -> project.addRole(r.role(), r.capacity()));
        Map<Long, Skill> skillById = findSkillsById(request.skills().stream().map(s -> s.skillId()).toList());
        request.skills().forEach(s -> project.addSkill(skillById.get(s.skillId()), s.required(), s.requiredLevelOrDefault()));
        project.validateHasMandatorySkill(); // PR #52 합의: 필수 기술 1개 이상
        project.assignLeaderRole(request.leaderRole());

        projectRepository.save(project); // skills·roles는 cascade로 같이 저장
        teamService.createTeam(project, leaderId, request.leaderRole());
        return project.getId();
    }

    public ProjectDetailResponse getDetail(Long projectId) {
        Project project = getProject(projectId);
        List<TeamMemberResponse> members = teamService.getMembers(projectId);
        return ProjectDetailResponse.of(project, members);
    }

    /**
     * 프로젝트 목록·검색 (B-2). 응답 DTO 변환을 트랜잭션 안에서 해야 roles·skills 지연 로딩이 된다.
     *
     * <p>부스트 정렬 (B-9): 노출 중이고 모집 중인 공고 중 결제가 먼저 끝난 순서로 최대 3개를 맨 위에 고정하고,
     * 고정된 공고에만 boosted = true (상단 노출 배지). 고정 번호를 한 번만 구해서 정렬과 배지에 같이 쓰므로 둘이 어긋나지 않는다.
     */
    public PageResponse<ProjectSummaryResponse> search(ProjectSearchCondition condition, Pageable pageable) {
        List<Long> pinnedIds = projectRepository.findBoostPinnedIds(condition, LocalDateTime.now(clock));
        Set<Long> pinned = Set.copyOf(pinnedIds);
        return PageResponse.of(projectRepository.search(condition, pageable, pinnedIds),
                p -> ProjectSummaryResponse.from(p, pinned.contains(p.getId())));
    }

    /**
     * 마이페이지 "내가 만든 프로젝트" (D-5). 목록 카드와 같은 모양, 상태와 상관없이 전부
     */
    public List<ProjectSummaryResponse> getMyProjects(Long leaderId) {
        return projectRepository.findByLeaderIdOrderByCreatedAtDescIdDesc(leaderId).stream()
                .map(ProjectSummaryResponse::from)
                .toList();
    }

    /**
     * 요청의 기술 번호들을 Skill로 바꾼다 (등록·수정 공통). 없는 번호가 하나라도 있으면 400 PROJECT_017.
     * skill 모듈의 Repository는 직접 부르지 않고 SkillService를 거친다 (상세 설계 6장 모듈 규칙).
     * 같은 번호가 두 번 오면 여기서는 한 번만 찾고, 중복 검사는 Project가 한다 (PROJECT_006).
     */
    public Map<Long, Skill> findSkillsById(Collection<Long> skillIds) {
        Set<Long> ids = new HashSet<>(skillIds);
        Map<Long, Skill> found = skillService.findAllByIds(List.copyOf(ids)).stream()
                .collect(Collectors.toMap(Skill::getId, Function.identity()));
        if (found.size() != ids.size()) {
            throw new ProjectException(ProjectErrorCode.SKILL_NOT_FOUND);
        }
        return found;
    }

    /**
     * 다른 모듈(지원·매칭)이 프로젝트가 필요할 때 쓰는 입구
     */
    public Project getProject(Long projectId) {
        return projectRepository.findById(projectId)
                .orElseThrow(() -> new ProjectException(ProjectErrorCode.PROJECT_NOT_FOUND));
    }


    /**
     * 결제(A-7)가 끝나면 부르는 입구. 같은 공고의 결제 두 건이 동시에 끝나도
     * 기간이 덮어쓰이지 않게 행을 잠그고(FOR UPDATE) 최신 값을 읽는다.
     */
    @Transactional
    public void extendBoost(Long projectId, LocalDateTime now, int days) {
        Project project = projectRepository.findByIdForUpdate(projectId)
                .orElseThrow(() -> new ProjectException(ProjectErrorCode.PROJECT_NOT_FOUND));
        project.extendBoost(now, days);
    }
}
