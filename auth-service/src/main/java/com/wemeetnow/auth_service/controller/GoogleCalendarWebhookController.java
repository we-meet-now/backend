package com.wemeetnow.auth_service.controller;

import com.wemeetnow.auth_service.dto.CommonApiResponse;
import com.wemeetnow.auth_service.service.GoogleCalendarSyncService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth/v1/google-calendar")
@RequiredArgsConstructor
public class GoogleCalendarWebhookController {
    private final GoogleCalendarSyncService sync;

    @Operation(summary = "Google 캘린더 변경 알림", description = "Google이 전송하는 채널 ID, 토큰 및 리소스 ID를 검증한 후 변경분 동기화를 예약합니다. 회원 JWT는 필요하지 않습니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "알림 수신", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "500", description = "동기화 상태 저장 실패", content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @PostMapping("/webhook")
    public ResponseEntity<CommonApiResponse<Void>> notification(
            @RequestHeader(value = "X-Goog-Channel-ID", required = false) String channelId,
            @RequestHeader(value = "X-Goog-Channel-Token", required = false) String token,
            @RequestHeader(value = "X-Goog-Resource-ID", required = false) String resourceId,
            @RequestHeader(value = "X-Goog-Resource-State", required = false) String resourceState) {
        sync.notification(channelId, token, resourceId, resourceState);
        return ResponseEntity.ok(CommonApiResponse.<Void>builder().statusCode("2000")
                .data(null).message("요청을 처리했습니다.").build());
    }
}
