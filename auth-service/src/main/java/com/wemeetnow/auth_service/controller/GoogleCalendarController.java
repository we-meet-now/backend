package com.wemeetnow.auth_service.controller;

import com.wemeetnow.auth_service.config.jwt.JwtUtil;
import com.wemeetnow.auth_service.domain.User;
import com.wemeetnow.auth_service.dto.CommonApiResponse;
import com.wemeetnow.auth_service.dto.GoogleCalendarDtos.*;
import com.wemeetnow.auth_service.service.GoogleCalendarEventService;
import com.wemeetnow.auth_service.service.GoogleCalendarService;
import com.wemeetnow.auth_service.service.UserLogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

@RestController
@RequestMapping("/api/auth/v1/google-calendar")
public class GoogleCalendarController {
    private static final String PATH = "/api/auth/v1/google-calendar";
    private final JwtUtil jwtUtil;
    private final GoogleCalendarService service;
    private final GoogleCalendarEventService events;
    private final UserLogService userLogService;

    @Autowired
    public GoogleCalendarController(JwtUtil jwtUtil, GoogleCalendarService service,
            GoogleCalendarEventService events, UserLogService userLogService) {
        this.jwtUtil = jwtUtil;
        this.service = service;
        this.events = events;
        this.userLogService = userLogService;
    }

    GoogleCalendarController(JwtUtil jwtUtil, GoogleCalendarService service, UserLogService userLogService) {
        this(jwtUtil, service, null, userLogService);
    }

    @Operation(summary = "Google 캘린더 연결 상태", description = "회원 JWT로 본인의 Google 계정 연결 상태를 조회합니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공", content = @Content(schema = @Schema(implementation = CommonApiResponse.class), examples = {
                    @ExampleObject(name = "연결됨", value = """
                            {"statusCode":"2000","data":{"connected":true,"email":"user@example.com"},"message":"요청을 처리했습니다."}
                            """),
                    @ExampleObject(name = "연결되지 않음", value = """
                            {"statusCode":"2000","data":{"connected":false,"email":null},"message":"요청을 처리했습니다."}
                            """)
            })),
            @ApiResponse(responseCode = "401", description = "회원 인증 실패", content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @GetMapping("/status")
    public ResponseEntity<CommonApiResponse<Status>> status(HttpServletRequest request) {
        return logged(request, PATH + "/status", user -> service.status(user.getId()));
    }

    @Operation(summary = "Google 캘린더 연결 시작", description = "회원 JWT로 Google 계정 선택 및 읽기·쓰기 권한 동의 URL을 생성합니다. 서비스 로그인 계정과 별도로 Google 계정을 선택할 수 있으며 유효기간은 10분입니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "동의 URL 생성", content = @Content(schema = @Schema(implementation = CommonApiResponse.class), examples = @ExampleObject(value = """
                    {"statusCode":"2000","data":{"url":"https://accounts.google.com/o/oauth2/v2/auth?client_id=example-client-id&redirect_uri=https%3A%2F%2Fexample.com%2Fcalendar&response_type=code&access_type=offline&prompt=select_account%20consent&state=example-state&scope=https%3A%2F%2Fwww.googleapis.com%2Fauth%2Fcalendar%20https%3A%2F%2Fwww.googleapis.com%2Fauth%2Fuserinfo.email"},"message":"요청을 처리했습니다."}
                    """))),
            @ApiResponse(responseCode = "401", description = "회원 인증 실패", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "500", description = "서버 설정 오류", content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @PostMapping("/authorize")
    public ResponseEntity<CommonApiResponse<Authorization>> authorize(HttpServletRequest request) {
        return logged(request, PATH + "/authorize", user -> service.authorize(user.getId()));
    }

    @Operation(summary = "Google 캘린더 연결 완료", description = "회원 JWT와 Google 동의 후 전달된 code, state를 제출합니다. state는 본인에게 발급된 값으로 1회만 사용할 수 있습니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "연결 성공", content = @Content(schema = @Schema(implementation = CommonApiResponse.class), examples = @ExampleObject(value = """
                    {"statusCode":"2000","data":{"connected":true,"email":"user@example.com"},"message":"요청을 처리했습니다."}
                    """))),
            @ApiResponse(responseCode = "400", description = "유효하지 않거나 만료된 요청 또는 캘린더 읽기·쓰기 권한 미동의", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "회원 인증 실패", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "502", description = "Google OAuth 클라이언트 오류, 오프라인 권한 누락 또는 Google 연동 실패", content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @PostMapping("/connect")
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            description = "Google 리디렉션에서 받은 인가 코드와 state",
            required = true,
            content = @Content(schema = @Schema(implementation = ConnectRequest.class), examples = @ExampleObject(value = """
                    {"code":"google-authorization-code","state":"example-state"}
                    """)))
    public ResponseEntity<CommonApiResponse<Status>> connect(@RequestBody(required = false) ConnectRequest body, HttpServletRequest request) {
        return logged(request, PATH + "/connect", user -> service.connect(user.getId(), body));
    }

    @Operation(summary = "Google 캘린더 월별 일정", description = "회원 JWT와 year, month, IANA timezone을 사용하여 주기적으로 동기화된 서비스 DB에서 기본 캘린더 일정을 조회합니다. 반복 일정은 DB에 저장된 반복 규칙과 예외를 기준으로 월별 발생 일정을 구성하며 종일 일정의 종료일은 제외됩니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공", content = @Content(schema = @Schema(implementation = CommonApiResponse.class), examples = @ExampleObject(value = """
                    {"statusCode":"2000","data":{"events":[{"id":"event-1","calendar":"내 캘린더","title":"회의","start":"2026-03-10T10:00:00+09:00","end":"2026-03-10T11:00:00+09:00","allDay":false,"editable":true},{"id":"event-2","calendar":"내 캘린더","title":"휴가","start":"2026-03-12","end":"2026-03-14","allDay":true,"editable":true}]},"message":"요청을 처리했습니다."}
                    """))),
            @ApiResponse(responseCode = "400", description = "잘못된 연월 또는 시간대", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "회원 인증 실패", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "409", description = "연결이 없거나 Google 권한이 만료됨", content = @Content(schema = @Schema(implementation = CommonApiResponse.class), examples = @ExampleObject(value = """
                    {"statusCode":"4090","data":null,"message":"Google 캘린더를 다시 연결해 주세요."}
                    """))),
            @ApiResponse(responseCode = "429", description = "Google 요청 한도 초과", content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "500", description = "저장된 캘린더 데이터 처리 실패", content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @GetMapping("/events")
    public ResponseEntity<CommonApiResponse<Events>> events(
            @Parameter(description = "조회 연도 (1900~2100)", example = "2026") @RequestParam int year,
            @Parameter(description = "조회 월 (1~12)", example = "3") @RequestParam int month,
            @Parameter(description = "IANA 시간대", example = "Asia/Seoul") @RequestParam String timezone, HttpServletRequest request) {
        return logged(request, PATH + "/events", user -> events == null
                ? service.events(user.getId(), year, month, timezone)
                : events.list(user.getId(), year, month, timezone));
    }

    @Operation(summary = "Google 캘린더 연결 해제", description = "회원 JWT로 본인의 Google 연결 정보와 동기화된 서비스 DB 복사본을 삭제합니다. Google의 일정은 삭제하지 않습니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "연결 정보 삭제", content = @Content(schema = @Schema(implementation = CommonApiResponse.class), examples = @ExampleObject(value = """
                    {"statusCode":"2000","data":null,"message":"요청을 처리했습니다."}
                    """))),
            @ApiResponse(responseCode = "401", description = "회원 인증 실패", content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @DeleteMapping("/connection")
    public ResponseEntity<CommonApiResponse<Void>> disconnect(HttpServletRequest request) {
        return logged(request, PATH + "/connection", user -> {
            service.disconnect(user.getId());
            return null;
        });
    }

    private <T> ResponseEntity<CommonApiResponse<T>> logged(HttpServletRequest request, String path, Function<User, T> action) {
        AtomicReference<User> authenticated = new AtomicReference<>();
        return userLogService.executeWithLogging(request,
                () -> authenticated.get() == null ? null : String.valueOf(authenticated.get().getId()), path, () -> {
                    User user = jwtUtil.getAuthenticatedUser(request);
                    authenticated.set(user);
                    return ResponseEntity.ok(CommonApiResponse.<T>builder().statusCode("2000")
                            .data(action.apply(user)).message("요청을 처리했습니다.").build());
                }, result -> result.getStatusCode().value());
    }
}
