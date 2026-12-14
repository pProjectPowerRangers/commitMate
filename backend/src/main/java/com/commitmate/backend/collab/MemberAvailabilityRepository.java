package com.commitmate.backend.collab;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface MemberAvailabilityRepository extends JpaRepository<MemberAvailability, Long> {

    List<MemberAvailability> findAllByProjectId(Long projectId);

    List<MemberAvailability> findAllByProjectIdIn(Collection<Long> projectIds);

    Optional<MemberAvailability> findByProjectIdAndUserId(Long projectId, Long userId);
}
