package com.wemeetnow.auth_service.controller;

import com.wemeetnow.auth_service.config.jwt.JwtUtil;
import com.wemeetnow.auth_service.domain.User;
import com.wemeetnow.auth_service.domain.enums.ErrorCode;
import com.wemeetnow.auth_service.dto.CommonApiResponse;
import com.wemeetnow.auth_service.dto.MemberLogoutRequest;
import com.wemeetnow.auth_service.exception.CustomException;
import com.wemeetnow.auth_service.service.MemberTokenRevocationService;
import com.wemeetnow.auth_service.service.UserLogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.concurrent.atomic.AtomicReference;

@RestController
@RequestMapping("/api/auth/v1/users")
@RequiredArgsConstructor
public class MemberLogoutController {
    private static final String PATH = "/api/auth/v1/users/logout";
    private final JwtUtil jwtUtil;
    private final MemberTokenRevocationService revocationService;
    private final UserLogService userLogService;

    @Operation(summary = "회원 로그아웃",
            description = "Authorization Bearer AccessToken과 같은 로그인에서 발급된 유효한 RefreshToken을 받아 두 토큰을 폐기합니다. AccessToken은 만료되었어도 됩니다. 다른 로그인 세션은 유지되며 동일한 요청은 재시도할 수 있습니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "토큰 폐기 성공",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "400", description = "RefreshToken 누락",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "인증 실패 또는 다른 로그인 세션의 토큰",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @PostMapping("/logout")
    public ResponseEntity<CommonApiResponse<Void>> logout(
            @RequestBody(required = false) MemberLogoutRequest body, HttpServletRequest request) {
        AtomicReference<User> authenticated = new AtomicReference<>();
        return userLogService.executeWithLogging(request,
                () -> authenticated.get() == null ? null : String.valueOf(authenticated.get().getId()),
                PATH, () -> {
                    User user = jwtUtil.getAuthenticatedUser(request);
                    authenticated.set(user);
                    if (body == null || body.refreshToken() == null || body.refreshToken().isBlank()) {
                        throw new CustomException(ErrorCode.INVALID_INPUT_VALUE);
                    }
                    revocationService.revoke(user, jwtUtil.getMemberAccessToken(request), body.refreshToken());
                    return ResponseEntity.ok(CommonApiResponse.<Void>builder()
                            .statusCode("2000").data(null).message("로그아웃했습니다.").build());
                }, result -> result.getStatusCode().value());
    }
}
