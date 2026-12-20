package com.commitmate.backend.user;

import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.user.ProfileUpdateRequest.SkillLevel;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @Valid 규칙 경계값 테스트. 스프링 없이 검사기만 직접 만들어서 돌린다 (빠르다).
 * 컨트롤러에서 이 검사에 걸리면 400 COMMON_001 "칸이름: 메시지"가 된다.
 */
class ProfileUpdateRequestTest {

    Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    @DisplayName("주당 시간 0·41은 걸리고, 1·40은 통과한다")
    void weeklyHoursBoundary() {
        assertThat(validate(request(0, Set.of(TimeSlot.WEEKEND), 3))).containsExactly("weeklyHours");
        assertThat(validate(request(41, Set.of(TimeSlot.WEEKEND), 3))).containsExactly("weeklyHours");
        assertThat(validate(request(1, Set.of(TimeSlot.WEEKEND), 3))).isEmpty();
        assertThat(validate(request(40, Set.of(TimeSlot.WEEKEND), 3))).isEmpty();
    }

    @Test
    @DisplayName("시간대가 0개면 걸린다")
    void emptyTimeSlots() {
        assertThat(validate(request(10, Set.of(), 3))).containsExactly("timeSlots");
    }

    @Test
    @DisplayName("기술 레벨 5는 걸리고, 칸 이름이 skills[0].level로 나온다")
    void levelOutOfRange() {
        assertThat(validate(request(10, Set.of(TimeSlot.WEEKEND), 5))).containsExactly("skills[0].level");
    }


    private List<String> validate(ProfileUpdateRequest request) {
        Set<ConstraintViolation<ProfileUpdateRequest>> violations = validator.validate(request);
        return violations.stream()
                .map(v -> v.getPropertyPath().toString())
                .toList();
    }

    private ProfileUpdateRequest request(Integer weeklyHours, Set<TimeSlot> timeSlots, int level) {
        return new ProfileUpdateRequest(
                null, null, null, null, null,
                weeklyHours, timeSlots, null,
                List.of(new SkillLevel(1L, level)), null, null, null);   // 포트폴리오·목표·회의 방식은 선택 입력
    }
}