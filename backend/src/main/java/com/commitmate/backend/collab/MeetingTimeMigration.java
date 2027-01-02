package com.commitmate.backend.collab;

import com.commitmate.backend.team.TeamService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.List;

/**
 * 옛 테이블(team_meeting_time, 팀마다 하나)의 모임 시간을 team_meeting으로 옮긴다.
 *
 * <p>왜 새 테이블인가: 옛 테이블의 project_id 유니크 제약은 ddl-auto: update로는 지워지지 않아 여러 개를 넣을 수 없다.
 * <p>옮긴 행은 지운다. 남겨 두면 팀장이 모임을 없앤 뒤 서버를 다시 켤 때 되살아난다.
 * 배포 서버에서 한 번 돈 뒤에는 MeetingTime·MeetingTimeRepository와 함께 지워도 된다.
 */
@Component
@Order(4)   // 협업 공간 시드(5)보다 먼저
@RequiredArgsConstructor
class MeetingTimeMigration implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(MeetingTimeMigration.class);

    private final MeetingTimeRepository oldRepository;
    private final TeamMeetingRepository meetingRepository;
    private final TeamService teamService;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        List<MeetingTime> olds = oldRepository.findAll();
        for (MeetingTime old : olds) {
            // 예전 달력은 프로젝트 시작일부터 표시했다 → 지난 모임이 사라지지 않게 같은 날부터 시작한다
            LocalDate from = teamService.findMyTeam(old.getProjectId(), old.getChosenBy())
                    .map(team -> team.project().startDate())
                    .orElse(old.getUpdatedAt().toLocalDate());
            LocalDate startsOn = from.with(TemporalAdjusters.nextOrSame(DayOfWeek.of(old.getDayOfWeek() + 1)));
            meetingRepository.save(new TeamMeeting(old.getProjectId(), old.getStartHour(), old.getEndHour(),
                    startsOn, null, old.getChosenBy(), old.getUpdatedAt()));
        }
        oldRepository.deleteAll(olds);
        if (!olds.isEmpty()) log.info("모임 시간 {}개를 team_meeting으로 옮겼습니다", olds.size());
    }
}
