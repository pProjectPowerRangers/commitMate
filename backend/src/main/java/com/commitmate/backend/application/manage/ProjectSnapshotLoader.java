package com.commitmate.backend.application.manage;

import com.commitmate.backend.application.ApplyErrorCode;
import com.commitmate.backend.application.ApplyException;
import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.matching.Availability;
import com.commitmate.backend.matching.MatchingService;
import com.commitmate.backend.matching.SkillRequirement;
import com.commitmate.backend.project.Project;
import com.commitmate.backend.project.ProjectService;
import com.commitmate.backend.project.ProjectSkill;
import com.commitmate.backend.skill.SkillRepository;
import com.commitmate.backend.team.TeamService;
import com.commitmate.backend.team.dto.TeamMemberResponse;
import com.commitmate.backend.user.User;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 프로젝트·팀·사용자 기술을 읽어서 {@link ProjectSnapshot}을 만든다 (C-4).
 *
 * <p>쿼리 수는 지원자·팀원 수와 상관없이 일정하다:
 * 프로젝트 1 + (요구 기술·역할·분야·시간대, batch fetch) + 팀·팀원 1 + 팀원 기술 1 + 기술 이름 1, 지원자 기술은 {@link #loadMembers} 1번 더.
 *
 * <p>트랜잭션은 부르는 서비스(@Transactional(readOnly = true))가 연다. 그래서 LAZY 필드를 여기서 꺼내도 된다.
 */
@Component
@RequiredArgsConstructor
class ProjectSnapshotLoader {

    private final ProjectService projectService;   // B 모듈 입구. 없으면 PROJECT_001(404)
    private final TeamService teamService;         // B 모듈 입구. 팀원 id 목록
    private final ApplicantUserRepository userRepository;
    private final SkillRepository skillRepository;

    /**
     * @param forbiddenMessage 팀장이 아닐 때 403 메시지 (목록·밸런스마다 문장만 다르게)
     */
    ProjectSnapshot load(Long leaderId, Long projectId, String forbiddenMessage) {
        Project project = projectService.getProject(projectId);         // 1. 없으면 404
        if (!project.isLeader(leaderId)) {                               // 2. 팀장 아니면 403 (C-3 승인·거절과 같은 코드)
            throw new ApplyException(ApplyErrorCode.NOT_LEADER, forbiddenMessage);
        }
        return snapshotOf(project);
    }

    /**
     * 팀장 확인 없이 읽는다 (C-9 내 매칭 미리보기). 누구나 볼 수 있는 프로젝트 상세와 같은 정보(요구 기술·팀 구성)만
     * 계산에 쓰고, 응답에는 팀원 개인의 기술을 내보내지 않는다 (팀 최고 레벨 숫자만).
     */
    ProjectSnapshot loadPublic(Long projectId) {
        return snapshotOf(projectService.getProject(projectId));        // 없으면 404 PROJECT_001
    }

    /** 이미 읽은 프로젝트로 스냅샷을 만든다. load·loadPublic 공통 */
    ProjectSnapshot snapshotOf(Project project) {
        Long projectId = project.getId();
        List<SkillRequirement> requirements = project.getSkills().stream()
                .map(s -> new SkillRequirement(s.getSkillId(), s.getRequiredLevel(), s.isRequired()))
                .toList();
        MatchingService.ProjectCriteria criteria = new MatchingService.ProjectCriteria(
                requirements,
                new Availability(project.getWeeklyHours(), project.getTimeSlots()),
                project.getFields().stream().map(ProjectField::name).collect(Collectors.toSet()));

        List<Long> memberIds = teamService.getMembers(projectId).stream()   // 팀장 먼저, 합류 순
                .map(TeamMemberResponse::userId)
                .toList();
        List<ProjectSnapshot.Member> members = loadMembers(memberIds);

        Map<Long, String> names = new HashMap<>();
        List<Long> requiredIds = project.getSkills().stream().map(ProjectSkill::getSkillId).toList();
        skillRepository.findAllById(requiredIds).forEach(s -> names.put(s.getId(), s.getName()));

        return new ProjectSnapshot(project, requirements, criteria, members, names);
    }

    /**
     * 사용자 여러 명을 기술·시간대와 함께 쿼리 한 번으로 읽는다. 순서는 ids 순서 그대로.
     * 지원자 목록에서도 쓴다 (지원자 기술 이름은 이때 같이 가져온 Skill에서 꺼낸다).
     */
    List<ProjectSnapshot.Member> loadMembers(Collection<Long> ids) {
        if (ids.isEmpty()) return List.of();
        Map<Long, User> byId = userRepository.findWithSkillsByIdIn(ids).stream()
                .collect(Collectors.toMap(User::getId, Function.identity(), (a, b) -> a));   // fetch join으로 같은 사용자가 두 줄 와도 하나만
        return ids.stream().map(id -> ProjectSnapshot.Member.of(id, byId.get(id))).toList();
    }
}
