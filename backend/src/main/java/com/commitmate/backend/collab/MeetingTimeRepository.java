package com.commitmate.backend.collab;

import org.springframework.data.jpa.repository.JpaRepository;

/** {@link MeetingTimeMigration}에서만 쓴다 */
public interface MeetingTimeRepository extends JpaRepository<MeetingTime, Long> {
}
