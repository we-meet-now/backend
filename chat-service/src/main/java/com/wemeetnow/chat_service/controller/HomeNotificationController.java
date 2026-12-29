package com.wemeetnow.chat_service.controller;

import com.wemeetnow.chat_service.constant.ApiStatusCode;
import com.wemeetnow.chat_service.domain.HomeNotification;
import com.wemeetnow.chat_service.dto.CommonApiResponse;
import com.wemeetnow.chat_service.dto.HomeNotificationPreferenceDto;
import com.wemeetnow.chat_service.exception.ChatRoomParticipantException;
import com.wemeetnow.chat_service.service.CommonService;
import com.wemeetnow.chat_service.service.HomeNotificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/chat/v1/home-notifications")
@RequiredArgsConstructor
public class HomeNotificationController {
    private final CommonService commonService;
    private final HomeNotificationService service;

    public record NotificationDto(Long id, Long roomId, String roomName, String category,
                                  String message, LocalDateTime createdAt, LocalDateTime readAt) {
        static NotificationDto from(HomeNotification n) {
            return new NotificationDto(n.getId(), n.getRoomId(), n.getRoomName(), n.getCategory(),
                    n.getMessage(), n.getCreatedAt(), n.getReadAt());
        }
    }
    public record CountDto(long count) {}

    private Long userId(String authorization) {
        return commonService.fetchUserFromAuthService(authorization).getUserId();
    }

    private <T> ResponseEntity<CommonApiResponse<T>> ok(T data) {
        return ResponseEntity.ok(CommonApiResponse.<T>builder().statusCode(ApiStatusCode.SUCCESS.getCode())
                .message("성공").data(data).build());
    }

    @Operation(summary = "홈 알림 목록", description = "Bearer 토큰으로 인증된 사용자의 최근 일반 알림 최대 100건을 조회합니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "인증 실패")
    })
    @GetMapping
    public ResponseEntity<CommonApiResponse<List<NotificationDto>>> list(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        return ok(service.list(userId(authorization)).stream().map(NotificationDto::from).toList());
    }

    @Operation(summary = "홈 미읽음 알림 수", description = "Bearer 토큰으로 인증된 사용자의 전체 미읽음 일반 알림 수를 조회합니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "인증 실패")
    })
    @GetMapping("/unread-count")
    public ResponseEntity<CommonApiResponse<CountDto>> count(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        return ok(new CountDto(service.unreadCount(userId(authorization))));
    }

    @Operation(summary = "홈 알림 읽음 처리", description = "Bearer 토큰으로 인증된 사용자의 알림 ID를 읽음 처리합니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "읽음 처리 성공", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "인증 실패"),
            @ApiResponse(responseCode = "404", description = "본인의 알림이 없음")
    })
    @PutMapping("/{id}/read")
    public ResponseEntity<CommonApiResponse<Void>> markRead(@PathVariable Long id, @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        if (!service.markRead(userId(authorization), id))
            throw new ChatRoomParticipantException(ApiStatusCode.RESOURCE_NOT_FOUND, HttpStatus.NOT_FOUND, "알림이 없습니다.");
        return ok(null);
    }

    @Operation(summary = "홈 알림 모두 읽음", description = "Bearer 토큰으로 인증된 사용자의 모든 일반 알림을 읽음 처리합니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "읽음 처리 성공", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "인증 실패")
    })
    @PutMapping("/read-all")
    public ResponseEntity<CommonApiResponse<Void>> markAllRead(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        service.markAllRead(userId(authorization));
        return ok(null);
    }

    @Operation(summary = "홈 알림 삭제", description = "Bearer 토큰으로 인증된 사용자의 일반 알림 ID를 삭제합니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "삭제 성공", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "인증 실패"),
            @ApiResponse(responseCode = "404", description = "본인의 알림이 없음")
    })
    @DeleteMapping("/{id}")
    public ResponseEntity<CommonApiResponse<Void>> delete(@PathVariable Long id, @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        if (!service.delete(userId(authorization), id))
            throw new ChatRoomParticipantException(ApiStatusCode.RESOURCE_NOT_FOUND, HttpStatus.NOT_FOUND, "알림이 없습니다.");
        return ok(null);
    }

    @Operation(summary = "일반 알림 설정 조회", description = "Bearer 토큰으로 인증된 사용자의 일정과 리마인드 수신 설정을 조회합니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "인증 실패")
    })
    @GetMapping("/preferences")
    public ResponseEntity<CommonApiResponse<HomeNotificationPreferenceDto>> preferences(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        return ok(service.preferences(userId(authorization)));
    }

    @Operation(summary = "일반 알림 설정 변경", description = "Bearer 토큰으로 인증된 사용자의 일정과 리마인드 수신 설정을 저장합니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "저장 성공", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "400", description = "요청 데이터 오류"),
            @ApiResponse(responseCode = "401", description = "인증 실패")
    })
    @PutMapping("/preferences")
    public ResponseEntity<CommonApiResponse<HomeNotificationPreferenceDto>> preferences(
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization, @RequestBody HomeNotificationPreferenceDto preference) {
        if (preference == null || !preference.complete())
            throw new ChatRoomParticipantException(ApiStatusCode.BAD_REQUEST, HttpStatus.BAD_REQUEST, "모든 알림 설정이 필요합니다.");
        return ok(service.updatePreferences(userId(authorization), preference));
    }
}
