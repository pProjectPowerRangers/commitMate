package com.commitmate.backend.ai.draft;

import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.global.exception.BusinessException;
import com.commitmate.backend.project.Project;
import com.commitmate.backend.project.ProjectSkill;
import com.commitmate.backend.skill.SkillCategory;
import com.commitmate.backend.skill.SkillResponse;
import com.commitmate.backend.skill.SkillService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 소개 글 → 공고 초안. AI는 제안만 하고, 화면에 내보낼지는 여기서 정한다.
 *
 * <p>답의 모양을 스키마로 정해 줘도 AI 답은 믿지 않고 전부 다시 검사한다.
 * 목록에 없는 기술·역할·분야는 버리고, 범위를 벗어난 숫자는 고친다.
 * 날짜는 글에 실제로 적힌 것만 쓴다({@link DraftDates}).
 * 역할이나 기술이 하나도 안 남으면 초안으로 쓸 수 없으니 실패(503)로 답한다.
 *
 * <p>글에 있는 전화번호·이메일·링크는 지우고 보낸다({@link ContactMasker}).
 *
 * <p>@Transactional을 붙이지 않은 이유: AI를 기다리는 몇 초 동안 DB 연결을 붙잡지 않으려고 (AiReasonService와 같음).
 */
@Service
@RequiredArgsConstructor
public class ProjectDraftService {

    static final int MAX_CAPACITY = 10;   // ProjectCreateRequest.RoleRequest와 같은 범위

    private final ProjectDrafter drafter;
    private final SkillService skillService;
    private final Clock clock;

    public boolean enabled() {
        return drafter.enabled();
    }

    public ProjectDraftResponse draft(String description) {
        List<SkillResponse> allSkills = skillService.search(null);
        String safeText = ContactMasker.mask(description);
        LocalDate today = LocalDate.now(clock);
        RawDraft raw = drafter.draft(safeText, today, allSkills.stream().map(SkillResponse::name).toList())
                .orElseThrow(() -> new BusinessException(AiErrorCode.DRAFT_FAILED));

        List<ProjectField> fields = raw.fields().stream()
                .map(name -> find(ProjectField.values(), name))
                .flatMap(Optional::stream)
                .distinct()
                .limit(Project.MAX_FIELDS)
                .toList();
        List<ProjectDraftResponse.Role> roles = roles(raw);
        List<ProjectDraftResponse.Skill> skills = skills(raw, allSkills);
        if (roles.isEmpty() || skills.isEmpty()) throw new BusinessException(AiErrorCode.DRAFT_FAILED);

        DraftDates dates = DraftDates.of(raw, safeText, today);
        return new ProjectDraftResponse(fields, roles, skills, dates.deadline(), dates.startDate(), dates.endDate());
    }

    /** 같은 역할이 두 번 나오면 처음 것만 쓴다 (서버가 역할 중복을 막는다: PROJECT_005) */
    private static List<ProjectDraftResponse.Role> roles(RawDraft raw) {
        Map<SkillCategory, Integer> capacities = new LinkedHashMap<>();
        for (RawDraft.Role r : raw.roles()) {
            if (r == null) continue;
            int capacity = r.capacity() == null ? 1 : Math.clamp(r.capacity(), 1, MAX_CAPACITY);
            find(SkillCategory.values(), r.role()).ifPresent(role -> capacities.putIfAbsent(role, capacity));
        }
        return capacities.entrySet().stream()
                .map(e -> new ProjectDraftResponse.Role(e.getKey(), e.getValue()))
                .toList();
    }

    /** 이름으로 DB의 기술을 찾는다. 없는 기술은 버리고, 같은 기술은 처음 것만 쓴다 (PROJECT_006) */
    private static List<ProjectDraftResponse.Skill> skills(RawDraft raw, List<SkillResponse> allSkills) {
        Map<String, SkillResponse> byName = allSkills.stream()
                .collect(Collectors.toMap(s -> s.name().toLowerCase(Locale.ROOT), Function.identity(), (a, b) -> a));
        Map<Long, ProjectDraftResponse.Skill> result = new LinkedHashMap<>();
        for (RawDraft.Skill s : raw.skills()) {
            if (s == null || s.name() == null) continue;
            SkillResponse found = byName.get(s.name().strip().toLowerCase(Locale.ROOT));
            if (found == null) continue;
            result.putIfAbsent(found.id(), new ProjectDraftResponse.Skill(
                    found.id(), found.name(), Boolean.TRUE.equals(s.required()), level(s.requiredLevel())));
        }
        return result.values().stream().limit(ProjectDraftPrompt.MAX_SKILLS).toList();
    }

    private static int level(Integer level) {
        boolean valid = level != null && level >= ProjectSkill.MIN_LEVEL && level <= ProjectSkill.MAX_LEVEL;
        return valid ? level : ProjectSkill.DEFAULT_LEVEL;
    }

    private static <E extends Enum<E>> Optional<E> find(E[] values, String name) {
        return Arrays.stream(values).filter(v -> Objects.equals(v.name(), name)).findFirst();
    }
}
