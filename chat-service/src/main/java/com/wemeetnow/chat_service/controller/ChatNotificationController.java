package com.wemeetnow.chat_service.controller;

import com.wemeetnow.chat_service.constant.ApiStatusCode;
import com.wemeetnow.chat_service.domain.ChatNotification;
import com.wemeetnow.chat_service.dto.CommonApiResponse;
import com.wemeetnow.chat_service.exception.ChatRoomParticipantException;
import com.wemeetnow.chat_service.service.ChatNotificationService;
import com.wemeetnow.chat_service.service.ChatPushService;
import com.wemeetnow.chat_service.service.CommonService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/chat/v1/notifications")
@RequiredArgsConstructor
public class ChatNotificationController {
    private final CommonService commonService;
    private final ChatNotificationService notifications;
    private final ChatPushService push;

    record NotificationDto(Long id, Long chatRoomId, String roomName, String senderName,
                           String message, LocalDateTime createdAt, LocalDateTime readAt) {
        static NotificationDto from(ChatNotification value) {
            return new NotificationDto(value.getId(), value.getChatRoomId(), value.getRoomName(),
                    value.getSenderName(), value.getMessage(), value.getCreatedAt(), value.getReadAt());
        }
    }
    record UnreadCountDto(long count) {}
    record SubscriptionRequest(String endpoint, String p256dh, String auth) {}
    record EndpointRequest(String endpoint) {}

    private Long userId(HttpServletRequest request) {
        return commonService.fetchUserFromAuthService(request.getHeader(HttpHeaders.AUTHORIZATION)).getUserId();
    }

    private static <T> CommonApiResponse<T> ok(T data) {
        return CommonApiResponse.<T>builder().statusCode(ApiStatusCode.SUCCESS.getCode())
                .message("성공").data(data).build();
    }

    @Operation(summary = "채팅 알림 목록", description = "Bearer 토큰으로 인증된 사용자의 최근 채팅 알림 최대 100건을 조회합니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "인증 실패")
    })
    @GetMapping
    public CommonApiResponse<List<NotificationDto>> list(HttpServletRequest request) {
        return ok(notifications.list(userId(request)).stream().map(NotificationDto::from).toList());
    }

    @Operation(summary = "읽지 않은 채팅 알림 수", description = "Bearer 토큰으로 인증된 사용자의 읽지 않은 전체 채팅 알림 수를 조회합니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "인증 실패")
    })
    @GetMapping("/unread-count")
    public CommonApiResponse<UnreadCountDto> unreadCount(HttpServletRequest request) {
        return ok(new UnreadCountDto(notifications.unreadCount(userId(request))));
    }

    @Operation(summary = "채팅 알림 읽음 처리", description = "Bearer 토큰으로 인증된 사용자의 알림 ID를 읽음 처리합니다. 이미 읽은 알림도 성공합니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "읽음 처리 성공", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "인증 실패"),
            @ApiResponse(responseCode = "404", description = "본인의 알림이 없음")
    })
    @PutMapping("/{id}/read")
    public CommonApiResponse<Void> markRead(@PathVariable Long id, HttpServletRequest request) {
        if (!notifications.markRead(userId(request), id)) {
            throw new ChatRoomParticipantException(ApiStatusCode.RESOURCE_NOT_FOUND, HttpStatus.NOT_FOUND, "알림이 없습니다.");
        }
        return ok(null);
    }

    @Operation(summary = "채팅 알림 모두 읽음 처리", description = "Bearer 토큰으로 인증된 사용자의 읽지 않은 채팅 알림 전체를 읽음 처리합니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "모두 읽음 처리 성공", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "인증 실패")
    })
    @PutMapping("/read-all")
    public CommonApiResponse<Void> markAllRead(HttpServletRequest request) {
        notifications.markAllRead(userId(request));
        return ok(null);
    }

    @Operation(summary = "채팅 알림 삭제", description = "Bearer 토큰으로 인증된 사용자의 알림 ID를 삭제합니다. 다른 사용자의 알림은 삭제할 수 없습니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "삭제 성공", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "인증 실패"),
            @ApiResponse(responseCode = "404", description = "알림이 없음")
    })
    @DeleteMapping("/{id}")
    public CommonApiResponse<Void> delete(@PathVariable Long id, HttpServletRequest request) {
        if (!notifications.delete(userId(request), id)) {
            throw new ChatRoomParticipantException(ApiStatusCode.RESOURCE_NOT_FOUND, HttpStatus.NOT_FOUND, "알림이 없습니다.");
        }
        return ok(null);
    }

    @Operation(summary = "웹 푸시 공개키", description = "Bearer 토큰으로 인증된 사용자에게 푸시 구독에 필요한 서버 공개키를 반환합니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "인증 실패"),
            @ApiResponse(responseCode = "503", description = "푸시 서버 설정 없음")
    })
    @GetMapping("/public-key")
    public CommonApiResponse<String> publicKey(HttpServletRequest request) {
        userId(request);
        try {
            return ok(push.publicKey());
        } catch (IllegalStateException ex) {
            throw new ChatRoomParticipantException(ApiStatusCode.SERVER_ERROR, HttpStatus.SERVICE_UNAVAILABLE, ex.getMessage());
        }
    }

    @Operation(summary = "웹 푸시 구독 등록", description = "Bearer 토큰으로 인증된 사용자의 브라우저 endpoint, p256dh, auth를 등록하거나 갱신합니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "등록 성공", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "400", description = "잘못된 구독 정보"),
            @ApiResponse(responseCode = "401", description = "인증 실패"),
            @ApiResponse(responseCode = "503", description = "푸시 서버 설정 없음")
    })
    @PostMapping("/subscriptions")
    public CommonApiResponse<Void> subscribe(@RequestBody SubscriptionRequest body, HttpServletRequest request) {
        Long user = userId(request);
        try {
            push.validateSubscription(body.endpoint(), body.p256dh(), body.auth());
        } catch (IllegalArgumentException ex) {
            throw new ChatRoomParticipantException(ApiStatusCode.BAD_REQUEST, HttpStatus.BAD_REQUEST, ex.getMessage());
        } catch (IllegalStateException ex) {
            throw new ChatRoomParticipantException(ApiStatusCode.SERVER_ERROR, HttpStatus.SERVICE_UNAVAILABLE, ex.getMessage());
        }
        notifications.saveSubscription(user, body.endpoint(), body.p256dh(), body.auth());
        return ok(null);
    }

    @Operation(summary = "웹 푸시 구독 해제", description = "Bearer 토큰으로 인증된 사용자의 해당 브라우저 endpoint 구독을 해제합니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "해제 성공", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "400", description = "endpoint 누락"),
            @ApiResponse(responseCode = "401", description = "인증 실패")
    })
    @DeleteMapping("/subscriptions")
    public CommonApiResponse<Void> unsubscribe(@RequestBody EndpointRequest body, HttpServletRequest request) {
        Long user = userId(request);
        if (body.endpoint() == null || body.endpoint().isBlank()) {
            throw new ChatRoomParticipantException(ApiStatusCode.BAD_REQUEST, HttpStatus.BAD_REQUEST, "endpoint가 필요합니다.");
        }
        notifications.deleteSubscription(user, body.endpoint());
        return ok(null);
    }
}
