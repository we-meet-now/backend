package com.wemeetnow.auth_service.controller;

import com.wemeetnow.auth_service.config.jwt.JwtUtil;
import com.wemeetnow.auth_service.domain.User;
import com.wemeetnow.auth_service.dto.CommonApiResponse;
import com.wemeetnow.auth_service.dto.GoogleCalendarDtos.CreateEventRequest;
import com.wemeetnow.auth_service.dto.GoogleCalendarDtos.Event;
import com.wemeetnow.auth_service.dto.GoogleCalendarDtos.UpdateEventRequest;
import com.wemeetnow.auth_service.service.GoogleCalendarEventService;
import com.wemeetnow.auth_service.service.UserLogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.concurrent.atomic.AtomicReference;

@RestController
@RequestMapping("/api/auth/v1/google-calendar/events")
@RequiredArgsConstructor
public class GoogleCalendarEventController {
    private static final String PATH = "/api/auth/v1/google-calendar/events/{eventId}";
    private final JwtUtil jwtUtil;
    private final GoogleCalendarEventService events;
    private final UserLogService logs;

    @Operation(summary = "기본 캘린더 일정 생성", description = "회원 JWT와 제목, 시작·종료 시각 및 종일 여부를 받아 Google 기본 캘린더에 일정을 생성하고 서비스 DB에도 즉시 저장합니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "생성 성공", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "400", description = "잘못된 일정 입력", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "회원 인증 실패", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "409", description = "연결 만료", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "502", description = "Google 요청 실패", content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @PostMapping
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            description = "생성할 일정의 제목, 시작·종료 시각, 종일 여부",
            required = true,
            content = @Content(schema = @Schema(implementation = CreateEventRequest.class)))
    public ResponseEntity<CommonApiResponse<Event>> create(
            @RequestBody(required = false) CreateEventRequest body, HttpServletRequest request) {
        AtomicReference<User> authenticated = new AtomicReference<>();
        return logs.executeWithLogging(request,
                () -> authenticated.get() == null ? null : String.valueOf(authenticated.get().getId()),
                "/api/auth/v1/google-calendar/events", () -> {
                    User user = jwtUtil.getAuthenticatedUser(request);
                    authenticated.set(user);
                    return ResponseEntity.ok(CommonApiResponse.<Event>builder().statusCode("2000")
                            .data(events.create(user.getId(), body)).message("요청을 처리했습니다.").build());
                }, result -> result.getStatusCode().value());
    }

    @Operation(summary = "기본 캘린더 일정 수정", description = "회원 JWT와 일정 ID, 제목, 시작·종료 시각 및 종일 여부를 받아 Google 기본 캘린더의 개별 일정을 수정합니다. 반복 일정은 선택한 발생 일정만 변경합니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "수정 성공", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "400", description = "잘못된 일정 입력", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "회원 인증 실패", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "404", description = "일정을 찾을 수 없음", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "409", description = "연결 만료 또는 더 최근 Google 변경과 충돌", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "502", description = "Google 요청 실패", content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @PatchMapping("/{eventId}")
    public ResponseEntity<CommonApiResponse<Void>> update(@PathVariable String eventId,
            @RequestBody(required = false) UpdateEventRequest body, HttpServletRequest request) {
        return logged(request, PATH, user -> events.update(user.getId(), eventId, body));
    }

    @Operation(summary = "기본 캘린더 일정 삭제", description = "회원 JWT와 일정 ID로 Google 기본 캘린더의 개별 일정을 삭제합니다. 반복 일정은 선택한 발생 일정만 삭제합니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "삭제 성공", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "400", description = "잘못된 일정 ID", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "회원 인증 실패", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "404", description = "일정을 찾을 수 없음", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "409", description = "연결 만료 또는 더 최근 Google 변경과 충돌", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "502", description = "Google 요청 실패", content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @DeleteMapping("/{eventId}")
    public ResponseEntity<CommonApiResponse<Void>> delete(@PathVariable String eventId, HttpServletRequest request) {
        return logged(request, PATH, user -> events.delete(user.getId(), eventId));
    }

    private ResponseEntity<CommonApiResponse<Void>> logged(HttpServletRequest request, String path,
            java.util.function.Consumer<User> action) {
        AtomicReference<User> authenticated = new AtomicReference<>();
        return logs.executeWithLogging(request,
                () -> authenticated.get() == null ? null : String.valueOf(authenticated.get().getId()), path, () -> {
                    User user = jwtUtil.getAuthenticatedUser(request);
                    authenticated.set(user);
                    action.accept(user);
                    return ResponseEntity.ok(CommonApiResponse.<Void>builder().statusCode("2000")
                            .data(null).message("요청을 처리했습니다.").build());
                }, result -> result.getStatusCode().value());
    }
}
