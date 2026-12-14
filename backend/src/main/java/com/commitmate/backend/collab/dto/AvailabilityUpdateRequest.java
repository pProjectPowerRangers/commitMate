package com.commitmate.backend.collab.dto;

import jakarta.validation.constraints.NotNull;

/** 내 가능 시간 저장. slots는 '0'/'1' 105글자 (MemberAvailability 설명 참고) */
public record AvailabilityUpdateRequest(@NotNull String slots) {
}
