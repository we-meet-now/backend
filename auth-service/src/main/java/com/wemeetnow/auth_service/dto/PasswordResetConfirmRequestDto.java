package com.wemeetnow.auth_service.dto;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class PasswordResetConfirmRequestDto {
    /** 인증번호 검증(/password-reset/verify) 성공 시 받은 1회용 토큰 */
    private String resetToken;
    private String newPassword;
    private String newPasswordConfirm;
}
