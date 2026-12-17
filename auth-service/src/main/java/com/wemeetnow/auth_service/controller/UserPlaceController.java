package com.wemeetnow.auth_service.controller;

import com.wemeetnow.auth_service.config.jwt.JwtUtil;
import com.wemeetnow.auth_service.domain.User;
import com.wemeetnow.auth_service.dto.CommonApiResponse;
import com.wemeetnow.auth_service.dto.UserPlaceRequest;
import com.wemeetnow.auth_service.dto.UserPlaceResponse;
import com.wemeetnow.auth_service.service.UserLogService;
import com.wemeetnow.auth_service.service.UserPlaceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

@RestController
@RequestMapping("/api/auth/v1/user-places")
@RequiredArgsConstructor
public class UserPlaceController {
    private static final String PATH = "/api/auth/v1/user-places";
    private final JwtUtil jwtUtil;
    private final UserPlaceService service;
    private final UserLogService userLogService;

    @Operation(summary = "내 장소 목록 조회", description = "회원 JWT로 인증하여 본인이 저장한 장소 목록을 조회합니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "인증 실패", content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @GetMapping
    public ResponseEntity<CommonApiResponse<List<UserPlaceResponse>>> list(HttpServletRequest request) {
        return logged(request, PATH, user -> response(HttpStatus.OK, service.list(user.getId()), "장소 목록을 조회했습니다."));
    }

    @Operation(summary = "내 장소 추가", description = "회원 JWT와 분류(HOME, WORK, OTHER), 장소명, 주소, 좌표가 필요합니다. OTHER는 별명이 필수입니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "저장 성공", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "400", description = "입력값 오류", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "인증 실패", content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @PostMapping
    public ResponseEntity<CommonApiResponse<UserPlaceResponse>> create(
            @RequestBody(required = false) UserPlaceRequest body, HttpServletRequest request) {
        return logged(request, PATH, user -> response(HttpStatus.CREATED, service.create(user, body), "장소를 저장했습니다."));
    }

    @Operation(summary = "내 장소 수정", description = "회원 JWT와 장소 ID, 전체 장소 정보가 필요합니다. 본인 장소만 수정할 수 있으며 OTHER는 별명이 필수입니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "수정 성공", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "400", description = "입력값 오류", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "인증 실패", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "404", description = "본인 장소를 찾을 수 없음", content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @PutMapping("/{id}")
    public ResponseEntity<CommonApiResponse<UserPlaceResponse>> update(
            @PathVariable Long id, @RequestBody(required = false) UserPlaceRequest body, HttpServletRequest request) {
        return logged(request, PATH + "/{id}", user -> response(HttpStatus.OK, service.update(user.getId(), id, body), "장소를 수정했습니다."));
    }

    @Operation(summary = "내 장소 삭제", description = "회원 JWT와 장소 ID로 본인이 저장한 장소를 삭제합니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "삭제 성공", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "인증 실패", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "404", description = "본인 장소를 찾을 수 없음", content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @DeleteMapping("/{id}")
    public ResponseEntity<CommonApiResponse<Void>> delete(@PathVariable Long id, HttpServletRequest request) {
        return logged(request, PATH + "/{id}", user -> {
            service.delete(user.getId(), id);
            return response(HttpStatus.OK, null, "장소를 삭제했습니다.");
        });
    }

    private <T> ResponseEntity<CommonApiResponse<T>> logged(HttpServletRequest request, String path,
                                                            Function<User, ResponseEntity<CommonApiResponse<T>>> action) {
        AtomicReference<User> authenticated = new AtomicReference<>();
        return userLogService.executeWithLogging(request,
                () -> authenticated.get() == null ? null : String.valueOf(authenticated.get().getId()),
                path, () -> {
                    User user = jwtUtil.getAuthenticatedUser(request);
                    authenticated.set(user);
                    return action.apply(user);
                }, result -> result.getStatusCode().value());
    }

    private <T> ResponseEntity<CommonApiResponse<T>> response(HttpStatus status, T data, String message) {
        return ResponseEntity.status(status).body(CommonApiResponse.<T>builder()
                .statusCode(status == HttpStatus.CREATED ? "2010" : "2000").data(data).message(message).build());
    }
}
