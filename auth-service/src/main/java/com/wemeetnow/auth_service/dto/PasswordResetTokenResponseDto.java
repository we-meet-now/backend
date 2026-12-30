package com.wemeetnow.auth_service.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
@AllArgsConstructor
public class PasswordResetTokenResponseDto {
    /** 새 비밀번호 저장(/password-reset/confirm)에 쓰는 1회용 토큰. 10분간 유효하다 */
    private String resetToken;
}
