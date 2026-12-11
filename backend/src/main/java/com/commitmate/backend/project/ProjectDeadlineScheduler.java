package com.commitmate.backend.project;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 매일 자정(서울 시간) 마감일이 지난 모집을 마감한다 (B-6).
 *
 * <p>zone을 적는 이유: cron은 기본으로 서버(JVM) 시간대를 따른다. EC2·Docker는 보통 UTC라
 * 적지 않으면 한국 시간 오전 9시에 돈다 (TimeConfig 주석과 같은 문제).
 *
 * <p>서버를 2대 이상 띄우면 둘 다 돈다. 같은 프로젝트를 두 번 마감하려 해도 두 번째는
 * 조회 조건(status = RECRUITING)에 안 걸려서 결과는 같지만, 그때는 ShedLock 같은 분산 락을 검토한다.
 */
@Component
@RequiredArgsConstructor
public class ProjectDeadlineScheduler {

    private static final Logger log = LoggerFactory.getLogger(ProjectDeadlineScheduler.class);

    static final String EVERY_MIDNIGHT = "0 0 0 * * *";    // 초 분 시 일 월 요일

    private final ProjectManageService projectManageService;

    @Scheduled(cron = EVERY_MIDNIGHT, zone = "Asia/Seoul")
    public void closeExpiredProjects() {
        int closed = projectManageService.closeExpiredProjects();
        log.info("마감일 지난 프로젝트 {}개를 마감했습니다.", closed);
    }
}
