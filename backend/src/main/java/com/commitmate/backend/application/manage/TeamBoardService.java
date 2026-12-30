package com.commitmate.backend.application.manage;

import com.commitmate.backend.application.Application;
import com.commitmate.backend.application.ApplicationRepository;
import com.commitmate.backend.application.ApplicationStatus;
import com.commitmate.backend.matching.ApplicantInsight;
import com.commitmate.backend.matching.ApplicantOrder;
import com.commitmate.backend.matching.MatchingService;
import com.commitmate.backend.matching.Score;
import com.commitmate.backend.matching.SkillEffect;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 팀장 도우미가 쓸 {@link TeamBoard}를 만든다. 점수는 지원자 탭과 같은 계산기({@link MatchingService})로 낸다.
 * 팀장이 아니면 여기서 403이라 AI를 부르기 전에 끝난다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TeamBoardService {

    private final ProjectSnapshotLoader loader;
    private final BalanceService balanceService;
    private final ApplicationRepository applicationRepository;
    private final MatchingService matchingService;

    public TeamBoard load(Long leaderId, Long projectId) {
        ProjectSnapshot snap = loader.load(leaderId, projectId, "팀장만 AI 도우미를 쓸 수 있습니다.");
        List<Application> applications =
                applicationRepository.findWithRoleByProject_IdAndStatus(projectId, ApplicationStatus.PENDING);
        Map<Long, ProjectSnapshot.Member> applicants = loader
                .loadMembers(applications.stream().map(Application::getApplicantId).distinct().toList()).stream()
                .collect(Collectors.toMap(ProjectSnapshot.Member::userId, Function.identity()));

        List<TeamBoard.Candidate> candidates = applications.stream()
                .map(app -> evaluate(snap, app, applicants.get(app.getApplicantId())))
                .sorted(Comparator.comparing(Evaluated::ranked, ApplicantOrder.DEFAULT))
                .map(Evaluated::candidate)
                .toList();
        return new TeamBoard(
                balanceService.balance(leaderId, projectId),
                snap.requirements(),
                snap.memberSkills(),
                snap.members().stream().map(ProjectSnapshot.Member::nickname).filter(Objects::nonNull).toList(),
                candidates);
    }

    private record Evaluated(TeamBoard.Candidate candidate, ApplicantOrder.Ranked ranked) {}

    private Evaluated evaluate(ProjectSnapshot snap, Application app, ProjectSnapshot.Member person) {
        MatchingService.Candidate input = new MatchingService.Candidate(person.skills(), person.availability(), person.interests());
        Score match = matchingService.match(snap.criteria(), input).total();
        Optional<Score> contribution = matchingService.contribution(snap.requirements(), snap.memberSkills(), person.skills());
        ApplicantInsight insight = matchingService.insight(
                snap.criteria(), snap.memberSkills(), input, snap.skillNames(), app.getRole().isFull());

        List<Map<Long, Integer>> after = new ArrayList<>(snap.memberSkills());
        after.add(person.skills());

        TeamBoard.Candidate candidate = new TeamBoard.Candidate(
                app.getId(), person.nickname(), app.getRole().getRole(), Math.max(0, app.getRole().remaining()),
                person.skills(), match.display(), contribution.map(Score::display).orElse(null),
                matchingService.coverage(snap.requirements(), after).display(),
                person.availability().weeklyHours(), person.availability().slots(),
                insight.skills().stream().filter(s -> s.effect() == SkillEffect.FILLS)
                        .map(ApplicantInsight.SkillComparison::name).toList(),
                insight.summary().requiredMissing());
        return new Evaluated(candidate, new ApplicantOrder.Ranked(app.getId(), contribution, match, app.getAppliedAt()));
    }
}
