package com.wemeetnow.auth_service.dto;

import io.swagger.v3.oas.annotations.media.Schema;

public record MemberLogoutRequest(
        @Schema(description = "현재 로그인에서 발급받은 RefreshToken", requiredMode = Schema.RequiredMode.REQUIRED)
        String refreshToken
) {}
