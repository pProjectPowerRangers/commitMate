package com.commitmate.backend.collab.dto;

import java.util.List;

/** 팀원 전원의 가능 시간. 아직 안 적은 팀원은 slots = null */
public record AvailabilityResponse(List<Member> members) {

    public record Member(Long userId, String name, boolean leader, String slots) {
    }
}
