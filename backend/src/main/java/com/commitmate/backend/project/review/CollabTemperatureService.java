package com.commitmate.backend.project.review;

import com.commitmate.backend.project.ProjectCompletedEvent;
import com.commitmate.backend.project.review.dto.KeywordCount;
import com.commitmate.backend.project.review.dto.TemperatureResponse;
import com.commitmate.backend.team.TeamService;
import com.commitmate.backend.team.dto.TeamMemberResponse;
import com.commitmate.backend.user.UserService;
import com.commitmate.backend.user.UserTemperature;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

/**
 * 협업 온도 (B-8, 상세 설계 4장): 프로젝트 완료 보너스와 프로필 표시.
 * 평가로 바뀌는 온도는 ReviewService가 처리한다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CollabTemperatureService {

    static final int TOP_PRAISES = 3;

    private final PeerReviewRepository reviewRepository;
    private final TeamService teamService;
    private final UserService userService;

    /**
     * 프로젝트를 완료까지 함께한 팀원(팀장 포함) 전원 +0.2.
     *
     * <p>@EventListener라서 완료 처리(ProjectManageService.changeStatus)와 같은 트랜잭션에서 바로 실행된다.
     * AFTER_COMMIT으로 하면 완료는 커밋됐는데 보너스만 실패하는 경우가 생겨서, 둘을 한 번에 성공·실패하게 묶었다.
     */
    @EventListener
    @Transactional
    public void onProjectCompleted(ProjectCompletedEvent event) {
        for (TeamMemberResponse member : teamService.getMembers(event.projectId())) {
            userService.adjustTemperature(member.userId(), ReviewRules.COMPLETION_BONUS, false);
        }
    }

    /**
     * 프로필의 협업 온도. 아쉬움 횟수는 본인(viewerId == userId)에게만 보여 준다. 없는 회원이면 404 USER_003.
     */
    public TemperatureResponse get(Long viewerId, Long userId) {
        UserTemperature t = userService.getTemperature(userId);
        boolean self = Objects.equals(viewerId, userId);

        List<KeywordCount> topPraises = reviewRepository.countPraises(userId).stream()
                .limit(TOP_PRAISES)
                .map(row -> {
                    PraiseKeyword keyword = (PraiseKeyword) row[0];
                    return new KeywordCount(keyword.name(), keyword.getLabel(), (Long) row[1]);
                })
                .toList();
        List<KeywordCount> regrets = self
                ? reviewRepository.countRegrets(userId).stream()
                        .map(row -> {
                            RegretKeyword keyword = (RegretKeyword) row[0];
                            return new KeywordCount(keyword.name(), keyword.getLabel(), (Long) row[1]);
                        })
                        .toList()
                : null;

        return new TemperatureResponse(
                t.userId(),
                t.temperature(),
                t.reviewCount(),
                t.reviewCount() < ReviewRules.FEW_REVIEWS,
                teamService.countCompletedProjects(userId),
                topPraises,
                regrets);
    }
}
