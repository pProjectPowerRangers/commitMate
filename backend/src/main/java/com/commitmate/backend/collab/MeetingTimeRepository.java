package com.commitmate.backend.collab;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface MeetingTimeRepository extends JpaRepository<MeetingTime, Long> {

    Optional<MeetingTime> findByProjectId(Long projectId);

    List<MeetingTime> findAllByProjectIdIn(Collection<Long> projectIds);
}
