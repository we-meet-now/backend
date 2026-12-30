package com.wemeetnow.auth_service.controller;

import com.wemeetnow.auth_service.dto.CommonApiResponse;
import com.wemeetnow.auth_service.dto.PasswordResetConfirmRequestDto;
import com.wemeetnow.auth_service.dto.PasswordResetTokenResponseDto;
import com.wemeetnow.auth_service.dto.VerificationRequestDto;
import com.wemeetnow.auth_service.dto.VerifyEmailRequestDto;
import com.wemeetnow.auth_service.service.PasswordResetService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "비밀번호 찾기 API", description = "가입한 이메일로 본인 확인 후 새 비밀번호를 설정하는 API (비로그인)")
@RestController
@RequestMapping("/api/auth/v1/password-reset")
@RequiredArgsConstructor
public class PasswordResetController {

    private final PasswordResetService passwordResetService;

    @Operation(
            summary = "비밀번호 재설정 인증번호 발송",
            description = "가입된 이메일이면 인증번호(5분 유효)를 보냅니다. 가입 여부와 관계없이 같은 응답을 주며, 같은 이메일로는 60초에 한 번만 요청할 수 있습니다."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "발송 요청 처리",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "400", description = "이메일 형식 오류 (4000)",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "429", description = "60초 내 재요청 (4290)",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @PostMapping("/send")
    public ResponseEntity<CommonApiResponse<Void>> sendCode(@RequestBody VerifyEmailRequestDto requestDto) {
        passwordResetService.sendCode(requestDto.getEmail());
        return ResponseEntity.ok(CommonApiResponse.<Void>builder()
                .statusCode("2000")
                .data(null)
                .message("가입된 이메일이면 인증번호가 도착해요. 메일함을 확인해 주세요.")
                .build());
    }

    @Operation(
            summary = "비밀번호 재설정 인증번호 확인",
            description = "인증번호가 맞으면 새 비밀번호 저장에 쓰는 1회용 resetToken(10분 유효)을 돌려줍니다. 5회 틀리면 인증번호를 다시 받기 전까지 확인할 수 없습니다."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "인증 성공", useReturnTypeSchema = true),
            @ApiResponse(responseCode = "400", description = "인증번호 불일치 (4002) 또는 만료 (4003)",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "429", description = "5회 실패로 잠김 (4291)",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @PostMapping("/verify")
    public ResponseEntity<CommonApiResponse<PasswordResetTokenResponseDto>> verifyCode(
            @RequestBody VerificationRequestDto requestDto) {
        String resetToken = passwordResetService.verifyCode(requestDto.getEmail(), requestDto.getCode());
        return ResponseEntity.ok(CommonApiResponse.<PasswordResetTokenResponseDto>builder()
                .statusCode("2000")
                .data(new PasswordResetTokenResponseDto(resetToken))
                .message("인증이 완료되었습니다.")
                .build());
    }

    @Operation(
            summary = "새 비밀번호 저장",
            description = "resetToken으로 새 비밀번호(6자 이상)를 저장합니다. 저장하면 기존에 로그인돼 있던 모든 기기의 회원 토큰이 무효화됩니다."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "비밀번호 변경 성공",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "400", description = "토큰 만료·재사용 (4004), 6자 미만 (4005), 확인 불일치 (4006)",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @PostMapping("/confirm")
    public ResponseEntity<CommonApiResponse<Void>> resetPassword(@RequestBody PasswordResetConfirmRequestDto requestDto) {
        passwordResetService.resetPassword(
                requestDto.getResetToken(), requestDto.getNewPassword(), requestDto.getNewPasswordConfirm());
        return ResponseEntity.ok(CommonApiResponse.<Void>builder()
                .statusCode("2000")
                .data(null)
                .message("비밀번호를 변경했어요.")
                .build());
    }
}
