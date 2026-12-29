package com.wemeetnow.auth_service.controller.friend;

import com.wemeetnow.auth_service.config.jwt.JwtUtil;
import com.wemeetnow.auth_service.domain.User;
import com.wemeetnow.auth_service.domain.enums.ErrorCode;
import com.wemeetnow.auth_service.dto.CommonApiResponse;
import com.wemeetnow.auth_service.dto.FriendRequestNotificationDto;
import com.wemeetnow.auth_service.dto.FriendAcceptanceNotificationDto;
import com.wemeetnow.auth_service.exception.CustomException;
import com.wemeetnow.auth_service.service.FriendRequestNotificationService;
import com.wemeetnow.auth_service.service.UserLogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

@RestController
@RequestMapping("/api/auth/v1/friend-request-notifications")
@RequiredArgsConstructor
public class FriendRequestNotificationController {
    private final JwtUtil jwtUtil;
    private final FriendRequestNotificationService notifications;
    private final UserLogService userLogService;

    public record CountDto(long count) {}

    private <T> ResponseEntity<CommonApiResponse<T>> ok(T data) {
        return ResponseEntity.ok(CommonApiResponse.<T>builder().statusCode("2000").data(data).message("성공").build());
    }

    @Operation(summary = "받은 친구 요청 알림 목록", description = "인증된 사용자의 수락 대기 중인 친구 요청 알림을 최근 100건까지 조회합니다.")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "조회 성공", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "인증 실패")})
    @GetMapping
    public ResponseEntity<CommonApiResponse<List<FriendRequestNotificationDto>>> list(HttpServletRequest request) {
        return ok(notifications.list(jwtUtil.getAuthenticatedUser(request).getId()));
    }

    @Operation(summary = "읽지 않은 친구 요청 알림 수", description = "인증된 사용자의 전체 미읽음 친구 요청 알림 수를 조회합니다.")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "조회 성공", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "인증 실패")})
    @GetMapping("/unread-count")
    public ResponseEntity<CommonApiResponse<CountDto>> count(HttpServletRequest request) {
        return ok(new CountDto(notifications.unreadCount(jwtUtil.getAuthenticatedUser(request).getId())));
    }

    @Operation(summary = "친구 요청 알림 읽음", description = "인증된 사용자가 받은 친구 요청 알림 ID를 읽음 처리합니다. 요청 수락은 하지 않습니다.")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "읽음 성공", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "인증 실패"), @ApiResponse(responseCode = "404", description = "본인의 알림이 없음")})
    @PutMapping("/{id}/read")
    public ResponseEntity<CommonApiResponse<Void>> markRead(@PathVariable Long id, HttpServletRequest request) {
        return logged(request, "/api/auth/v1/friend-request-notifications/{id}/read", user -> {
            if (!notifications.markRead(user.getId(), id))
                throw new CustomException(ErrorCode.FRIEND_INVITATION_NOT_FOUND);
            return ok(null);
        });
    }

    @Operation(summary = "친구 요청 알림 모두 읽음", description = "인증된 사용자의 모든 친구 요청 알림을 읽음 처리합니다.")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "읽음 성공", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "인증 실패")})
    @PutMapping("/read-all")
    public ResponseEntity<CommonApiResponse<Void>> markAllRead(HttpServletRequest request) {
        return logged(request, "/api/auth/v1/friend-request-notifications/read-all", user -> {
            notifications.markAllRead(user.getId());
            return ok(null);
        });
    }

    @Operation(summary = "친구 요청 알림 삭제", description = "인증된 사용자의 친구 요청 알림 ID만 숨깁니다. 친구 요청 자체는 유지됩니다.")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "삭제 성공", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "인증 실패"), @ApiResponse(responseCode = "404", description = "본인의 알림이 없음")})
    @DeleteMapping("/{id}")
    public ResponseEntity<CommonApiResponse<Void>> delete(@PathVariable Long id, HttpServletRequest request) {
        return logged(request, "/api/auth/v1/friend-request-notifications/{id}", user -> {
            if (!notifications.delete(user.getId(), id))
                throw new CustomException(ErrorCode.FRIEND_INVITATION_NOT_FOUND);
            return ok(null);
        });
    }

    @Operation(summary = "친구 요청 수락", description = "인증된 사용자가 받은 대기 중인 친구 요청 ID를 수락하고 요청자에게 수락 알림을 생성합니다.")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "수락 성공", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "인증 실패"), @ApiResponse(responseCode = "404", description = "대기 중인 본인의 요청이 없음")})
    @PostMapping("/{id}/accept")
    public ResponseEntity<CommonApiResponse<Void>> accept(@PathVariable Long id, HttpServletRequest request) {
        return logged(request, "/api/auth/v1/friend-request-notifications/{id}/accept", user -> {
            if (!notifications.accept(user.getId(), id)) throw new CustomException(ErrorCode.FRIEND_INVITATION_NOT_FOUND);
            return ok(null);
        });
    }

    @Operation(summary = "친구 요청 거절", description = "인증된 사용자가 받은 대기 중인 친구 요청 ID를 거절합니다.")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "거절 성공", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "인증 실패"), @ApiResponse(responseCode = "404", description = "대기 중인 본인의 요청이 없음")})
    @PostMapping("/{id}/reject")
    public ResponseEntity<CommonApiResponse<Void>> reject(@PathVariable Long id, HttpServletRequest request) {
        return logged(request, "/api/auth/v1/friend-request-notifications/{id}/reject", user -> {
            if (!notifications.reject(user.getId(), id)) throw new CustomException(ErrorCode.FRIEND_INVITATION_NOT_FOUND);
            return ok(null);
        });
    }

    @Operation(summary = "친구 요청 수락 알림 목록", description = "인증된 사용자의 친구 요청을 상대방이 수락한 알림을 최근 100건까지 조회합니다.")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "조회 성공", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "인증 실패")})
    @GetMapping("/acceptances")
    public ResponseEntity<CommonApiResponse<List<FriendAcceptanceNotificationDto>>> acceptances(HttpServletRequest request) {
        return ok(notifications.acceptances(jwtUtil.getAuthenticatedUser(request).getId()));
    }

    @Operation(summary = "미읽음 친구 수락 알림 수", description = "인증된 사용자의 전체 미읽음 친구 수락 알림 수를 조회합니다.")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "조회 성공", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "인증 실패")})
    @GetMapping("/acceptances/unread-count")
    public ResponseEntity<CommonApiResponse<CountDto>> acceptanceCount(HttpServletRequest request) {
        return ok(new CountDto(notifications.unreadAcceptanceCount(jwtUtil.getAuthenticatedUser(request).getId())));
    }

    @Operation(summary = "친구 수락 알림 읽음", description = "인증된 사용자의 친구 수락 알림 ID를 읽음 처리합니다.")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "읽음 성공", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "인증 실패"), @ApiResponse(responseCode = "404", description = "본인의 알림이 없음")})
    @PutMapping("/acceptances/{id}/read")
    public ResponseEntity<CommonApiResponse<Void>> markAcceptanceRead(@PathVariable Long id, HttpServletRequest request) {
        return logged(request, "/api/auth/v1/friend-request-notifications/acceptances/{id}/read", user -> {
            if (!notifications.markAcceptanceRead(user.getId(), id)) throw new CustomException(ErrorCode.FRIEND_INVITATION_NOT_FOUND);
            return ok(null);
        });
    }

    @Operation(summary = "친구 수락 알림 모두 읽음", description = "인증된 사용자의 모든 친구 수락 알림을 읽음 처리합니다.")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "읽음 성공", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "인증 실패")})
    @PutMapping("/acceptances/read-all")
    public ResponseEntity<CommonApiResponse<Void>> markAllAcceptancesRead(HttpServletRequest request) {
        return logged(request, "/api/auth/v1/friend-request-notifications/acceptances/read-all", user -> {
            notifications.markAllAcceptancesRead(user.getId());
            return ok(null);
        });
    }

    @Operation(summary = "친구 수락 알림 삭제", description = "인증된 사용자의 친구 수락 알림만 숨기며 친구 관계는 유지합니다.")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "삭제 성공", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "인증 실패"), @ApiResponse(responseCode = "404", description = "본인의 알림이 없음")})
    @DeleteMapping("/acceptances/{id}")
    public ResponseEntity<CommonApiResponse<Void>> deleteAcceptance(@PathVariable Long id, HttpServletRequest request) {
        return logged(request, "/api/auth/v1/friend-request-notifications/acceptances/{id}", user -> {
            if (!notifications.deleteAcceptance(user.getId(), id)) throw new CustomException(ErrorCode.FRIEND_INVITATION_NOT_FOUND);
            return ok(null);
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
                }, response -> response.getStatusCode().value());
    }
}
