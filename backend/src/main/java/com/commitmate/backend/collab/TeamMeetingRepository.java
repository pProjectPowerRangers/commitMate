package com.commitmate.backend.collab;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface TeamMeetingRepository extends JpaRepository<TeamMeeting, Long> {

    List<TeamMeeting> findAllByProjectId(Long projectId);

    List<TeamMeeting> findAllByProjectIdIn(Collection<Long> projectIds);
}
