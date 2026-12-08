package com.commitmate.backend.auth;

import com.commitmate.backend.auth.dto.LoginResponse;

public record LoginResult(LoginResponse response, String refreshToken) {
}
