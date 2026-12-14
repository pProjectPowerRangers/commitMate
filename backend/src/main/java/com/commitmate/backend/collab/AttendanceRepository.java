package com.commitmate.backend.collab;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AttendanceRepository extends JpaRepository<Attendance, Long> {

    List<Attendance> findAllByProjectIdAndAttendedOnBetweenOrderByCheckedAtAsc(Long projectId, LocalDate from, LocalDate to);

    Optional<Attendance> findByProjectIdAndUserIdAndAttendedOn(Long projectId, Long userId, LocalDate attendedOn);

    /** 목록 화면: 프로젝트별 오늘 체크인한 사람 수를 한 번에 [projectId, count] */
    @Query("select a.projectId, count(a) from Attendance a where a.projectId in :projectIds and a.attendedOn = :day group by a.projectId")
    List<Object[]> countGroupByProjectIdOn(@Param("projectIds") Collection<Long> projectIds, @Param("day") LocalDate day);
}
