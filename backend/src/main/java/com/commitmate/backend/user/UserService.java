package com.commitmate.backend.user;

import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.skill.Skill;
import com.commitmate.backend.skill.SkillService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final SkillService skillService;

    public UserService(UserRepository userRepository, SkillService skillService) {
        this.userRepository = userRepository;
        this.skillService = skillService;
    }

    /**
     * 프로필 조회 (내 것이든 남의 것이든 같은 메서드). 없는 번호면 404 USER_003.
     */
    @Transactional(readOnly = true)
    public ProfileResponse getProfile(Long userId) {
        User user = findUser(userId);
        return ProfileResponse.from(user);
    }

    @Transactional
    public ProfileResponse updateProfile(Long userId, ProfileUpdateRequest request) {
        User user = findUser(userId);

        Map<Skill, Integer> newLevels = toSkillLevels(request.skills());

        Set<ProjectField> interests = request.interests() == null ? Set.of() : request.interests();
        user.updateProfile( // 기술 말고 나머지 칸 전부 덮어쓰기
                request.major(), request.grade(), request.intro(), request.githubUrl(),
                request.preferredRole(), request.weeklyHours(), request.timeSlots(), interests);
        user.updateCollaboration(request.portfolioUrl(), request.collabGoal(), request.meetingStyle()); // 협업 방식 칸 (사용자 테스트 반영)
        user.changeSkills(newLevels); // 기술: 빠진 건 삭제, 있는 건 레벨 변경, 새 건 추가

        return ProfileResponse.from(user); // 바뀐 프로필을 돌려준다 (프론트가 다시 조회하지 않아도 되게)
    }

    // 회원 + 기술 + 기술 이름을 한 번에 찾는다. 없으면 404
    private User findUser(Long userId) {
        return userRepository.findWithSkillsById(userId) // 4단계에서 만든 EntityGraph 조회
                .orElseThrow(() -> new UserException(UserErrorCode.USER_NOT_FOUND)); // 없으면 404 USER_003
    }

    // 요청의 [기술 번호, 레벨] 목록을 [기술 엔티티 → 레벨]로 바꾼다
    private Map<Skill, Integer> toSkillLevels(List<ProfileUpdateRequest.SkillLevel> requested) {
        Set<Long> seen = new HashSet<>();
        for (ProfileUpdateRequest.SkillLevel item : requested) {
            if (!seen.add(item.skillId())) {
                throw new UserException(UserErrorCode.DUPLICATE_SKILL); // 400 USER_002
            }
        }

        List<Skill> found = skillService.findAllByIds(List.copyOf(seen));
        if (found.size() != seen.size()) {
            throw new UserException(UserErrorCode.SKILL_NOT_FOUND); // 400 USER_004
        }

        Map<Long, Skill> skillById = new LinkedHashMap<>();
        for (Skill skill : found) {
            skillById.put(skill.getId(), skill);
        }

        Map<Skill, Integer> result = new LinkedHashMap<>();
        for (ProfileUpdateRequest.SkillLevel item : requested) {
            result.put(skillById.get(item.skillId()), item.level());
        }
        return result;
    }


    /** 협업 온도 현재 값 (B-8 프로필 표시용). 없는 번호면 404 USER_003 */
    @Transactional(readOnly = true)
    public UserTemperature getTemperature(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UserException(UserErrorCode.USER_NOT_FOUND));
        return new UserTemperature(user.getId(), user.getTemperature(), user.getReviewCount());
    }

    /**
     * 협업 온도를 바꾼다 (B-8). 0~99 밖으로 나가면 끝값으로 자른다. 부르는 쪽 트랜잭션에 같이 들어간다.
     *
     * @param review 평가 한 건이면 true → 받은 평가 수도 +1 (프로젝트 완료 보너스는 false)
     */
    @Transactional
    public void adjustTemperature(Long userId, BigDecimal delta, boolean review) {
        userRepository.addTemperature(userId, delta, review ? 1 : 0, MIN_TEMPERATURE, MAX_TEMPERATURE);
    }

    /**
     * 협업 온도 0~99℃ (상세 설계 4장). 온도 규칙은 project.review.ReviewRules에 있지만,
     * user 모듈이 project 모듈을 모르게(의존 방향 project → user) 범위만 여기 따로 둔다
     */
    private static final BigDecimal MIN_TEMPERATURE = BigDecimal.ZERO;
    private static final BigDecimal MAX_TEMPERATURE = new BigDecimal("99");

    /** 회원 번호 → 이름 (협업 공간 팀원 표시). 없는 번호는 결과에서 빠진다 */
    @Transactional(readOnly = true)
    public Map<Long, String> getNames(Collection<Long> userIds) {
        Map<Long, String> names = new HashMap<>();
        userRepository.findAllById(userIds).forEach(user -> names.put(user.getId(), user.getName()));
        return names;
    }
}
