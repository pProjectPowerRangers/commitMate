package com.commitmate.backend.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record SignupRequest(

        @NotBlank(message = "이메일을 입력해 주세요")
        @Email(message = "이메일 형식이 올바르지 않습니다")
        @Size(max = 100, message = "이메일은 100자 이내로 입력해 주세요") // User 테이블 email 길이와 같게
        String email,

        @NotBlank(message = "비밀번호를 입력해 주세요")
        @Size(min = 8, max = 20, message = "비밀번호는 8~20자로 입력해 주세요")
        @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).+$", message = "비밀번호는 영문과 숫자를 모두 포함해야 합니다")
        // 정규식 뜻 : 영문 하나 이상, 그리고 숫자 하나 이상 들어 있어야 한다.
        String password,

        @NotBlank(message = "이름을 입력해 주세요")
        @Size(max = 30, message = "이름은 30자 이내로 입력해 주세요") // User 테이블 name 길이와 같게
        String name
) {
}
