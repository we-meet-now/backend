package com.wemeetnow.auth_service.controller;

import com.wemeetnow.auth_service.config.jwt.JwtUtil;
import com.wemeetnow.auth_service.domain.User;
import com.wemeetnow.auth_service.domain.enums.ErrorCode;
import com.wemeetnow.auth_service.dto.*;
import com.wemeetnow.auth_service.exception.CustomException;
import com.wemeetnow.auth_service.service.UserService;
import com.wemeetnow.auth_service.service.UserLogService;
import io.jsonwebtoken.Claims;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

@Tag(name = "사용자 API", description = "회원가입, 로그인, 사용자 정보 조회 관련 API")
@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/auth/v1/users")
public class UserApiController {
    private final UserService userService;
    private final JwtUtil jwtUtil;
    private final UserLogService userLogService;

    @Operation(
            summary = "회원가입",
            description = "이메일, 비밀번호, 사용자 이름을 받아 계정을 생성합니다. 인증 없이 호출할 수 있으며, "
                    + "가입 성공과 실패 요청의 식별자 및 요청 정보를 USER_LOG에 기록합니다."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "회원가입 성공", useReturnTypeSchema = true),
            @ApiResponse(responseCode = "400", description = "요청 본문 또는 필수 회원가입 정보 누락",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "500", description = "회원가입 처리 중 서버 오류",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @PostMapping("/join")
    public ResponseEntity<CommonApiResponse<UserJoinResponseDto>> join(
            @RequestBody UserJoinRequestDto requestDto,
            HttpServletRequest servletRequest
    ) {
        return userLogService.executeWithLogging(
                servletRequest,
                () -> resolveUserIdByEmail(requestDto == null ? null : requestDto.getEmail()),
                "/api/auth/v1/users/join",
                () -> performJoin(requestDto),
                response -> response.getStatusCode().value()
        );
    }

    private ResponseEntity<CommonApiResponse<UserJoinResponseDto>> performJoin(UserJoinRequestDto requestDto) {
        if (requestDto == null) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(
                    CommonApiResponse.<UserJoinResponseDto>builder()
                            .statusCode("4000")
                            .data(null)
                            .message("요청 데이터가 비어 있습니다.")
                            .build()
            );
        }
        if (requestDto.getEmail() == null || requestDto.getEmail().trim().isEmpty()) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(
                    CommonApiResponse.<UserJoinResponseDto>builder()
                            .statusCode("4000")
                            .data(null)
                            .message("이메일을 입력해 주세요.")
                            .build()
            );
        }
        if (requestDto.getPassword() == null || requestDto.getPassword().isEmpty()) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(
                    CommonApiResponse.<UserJoinResponseDto>builder()
                            .statusCode("4000")
                            .data(null)
                            .message("비밀번호를 입력해 주세요.")
                            .build()
            );
        }
        if (requestDto.getPasswordCorrect() == null || requestDto.getPasswordCorrect().isEmpty()) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(
                    CommonApiResponse.<UserJoinResponseDto>builder()
                            .statusCode("4000")
                            .data(null)
                            .message("비밀번호 확인을 입력해 주세요.")
                            .build()
            );
        }
        if (requestDto.getUsername() == null || requestDto.getUsername().trim().isEmpty()) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(
                    CommonApiResponse.<UserJoinResponseDto>builder()
                            .statusCode("4000")
                            .data(null)
                            .message("사용자 이름을 입력해 주세요.")
                            .build()
            );
        }

        UserJoinResponseDto responseDto = userService.join(requestDto);
        return ResponseEntity.status(HttpStatus.CREATED).body(
                CommonApiResponse.<UserJoinResponseDto>builder()
                        .statusCode("2010")
                        .data(responseDto)
                        .message("회원가입 성공")
                        .build()
        );
    }

    @Operation(
            summary = "로그인",
            description = "이메일과 비밀번호로 로그인하고 Access Token과 Refresh Token을 발급합니다. "
                    + "인증 없이 호출할 수 있으며, 계정 식별자와 요청 정보는 성공·실패 모두 USER_LOG에 기록합니다."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "202", description = "로그인 성공 및 토큰 발급", useReturnTypeSchema = true),
            @ApiResponse(responseCode = "400", description = "요청 본문 또는 필수 로그인 정보 누락",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "500", description = "계정이 없거나 비밀번호가 일치하지 않아 로그인 실패",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @PostMapping("/login")
    public ResponseEntity<CommonApiResponse<UserLoginResponseDto>> login(
            @RequestBody UserLoginRequestDto requestDto,
            HttpServletRequest servletRequest
    ) {
        return userLogService.executeWithLogging(
                servletRequest,
                () -> resolveUserIdByEmail(requestDto == null ? null : requestDto.getEmail()),
                "/api/auth/v1/users/login",
                () -> performLogin(requestDto),
                response -> response.getStatusCode().value()
        );
    }

    private ResponseEntity<CommonApiResponse<UserLoginResponseDto>> performLogin(UserLoginRequestDto requestDto) {
        if (requestDto == null) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(
                    CommonApiResponse.<UserLoginResponseDto>builder()
                            .statusCode("4000")
                            .data(null)
                            .message("요청 데이터가 비어 있습니다.")
                            .build()
            );
        }
        if (requestDto.getEmail() == null || requestDto.getEmail().trim().isEmpty()) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(
                    CommonApiResponse.<UserLoginResponseDto>builder()
                            .statusCode("4000")
                            .data(null)
                            .message("이메일을 입력해 주세요.")
                            .build()
            );
        }
        if (requestDto.getPassword() == null || requestDto.getPassword().isEmpty()) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(
                    CommonApiResponse.<UserLoginResponseDto>builder()
                            .statusCode("4000")
                            .data(null)
                            .message("비밀번호를 입력해 주세요.")
                            .build()
            );
        }

        UserLoginResponseDto responseDto = userService.login(requestDto);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(
                CommonApiResponse.<UserLoginResponseDto>builder()
                        .statusCode("2020")
                        .data(responseDto)
                        .message("로그인 성공")
                        .build()
        );
    }

    private String resolveUserIdByEmail(String email) {
        return userService.getUserIdByEmail(email)
                .map(String::valueOf)
                .orElse(null);
    }

    @Operation(
            summary = "로그인 상태 확인",
            description = "Authorization 헤더의 JWT 토큰 유효성을 검증하고 토큰에 담긴 사용자 정보(userId, email, role, 만료시간)를 반환합니다."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "유효한 토큰 (사용자 정보 반환)", useReturnTypeSchema = true),
            @ApiResponse(responseCode = "401", description = "토큰 만료 또는 유효하지 않은 토큰",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @GetMapping("/check-is-logined")
    public ResponseEntity<CommonApiResponse<CheckLoginResponseDto>> checkIsLogined(HttpServletRequest request) {
        String authorizationHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
        String token = authorizationHeader.replace("Bearer ", "");

        if (JwtUtil.isExpired(token)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
                    CommonApiResponse.<CheckLoginResponseDto>builder()
                            .statusCode("4010")
                            .data(null)
                            .message("토큰이 만료되었습니다.")
                            .build()
            );
        }

        Claims claims = JwtUtil.extractAllClaims(token);
        CheckLoginResponseDto responseDto = CheckLoginResponseDto.builder()
                .userId(claims.get("userId", Long.class))
                .email(claims.get("email", String.class))
                .role(claims.get("role", String.class))
                .expiration(claims.getExpiration())
                .build();

        return ResponseEntity.ok(CommonApiResponse.<CheckLoginResponseDto>builder()
                .statusCode("2000")
                .data(responseDto)
                .message("유효한 토큰입니다.")
                .build());
    }

    @Operation(
            summary = "전체 사용자 테이블 조회",
            description = "로그인 없이 등록된 모든 사용자 테이블의 컬럼 정보를 조회합니다. 비밀번호 해시, 연락처 및 주소 등 민감정보가 포함됩니다."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "사용자 테이블 조회 성공",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "500", description = "서버 오류",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @GetMapping("/all")
    public ResponseEntity<CommonApiResponse<List<UserTableRowDto>>> getUsersAll() {
        List<UserTableRowDto> allUsers = userService.getAllUsers().stream()
                .map(UserTableRowDto::fromEntity)
                .toList();

        return ResponseEntity.ok(CommonApiResponse.<List<UserTableRowDto>>builder()
                .statusCode("2000")
                .data(allUsers)
                .message("전체 사용자 테이블 조회 성공")
                .build());
    }

    @Operation(
            summary = "AccessToken으로 userId 조회",
            description = "Authorization 헤더의 JWT AccessToken을 파싱하여 사용자 ID(userId)를 반환합니다. MSA 서비스 간 내부 호출에 사용됩니다."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "userId 조회 성공", useReturnTypeSchema = true),
            @ApiResponse(responseCode = "401", description = "토큰 만료 또는 유효하지 않은 토큰",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "404", description = "게스트 UUID에 해당하는 사용자를 찾을 수 없음",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @GetMapping("/get-id")
    public ResponseEntity<CommonApiResponse<AuthUserDto>> getUserIdFromAccessToken(HttpServletRequest request) {
        String authorizationHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
        String token = authorizationHeader.replace("Bearer ", "");

        if (JwtUtil.isExpired(token)) {
            AuthUserDto errorDto = AuthUserDto.builder().userId(0L).statusCd("4010").statusMsg("토큰이 만료되었습니다.").build();
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
                    CommonApiResponse.<AuthUserDto>builder()
                            .statusCode("4010")
                            .data(errorDto)
                            .message("토큰이 만료되었습니다.")
                            .build()
            );
        }

        Long userId = JwtUtil.getId(token);
        AuthUserDto responseDto = AuthUserDto.builder()
                .userId(userId)
                .statusCd("2000")
                .statusMsg("success")
                .build();

        return ResponseEntity.ok(CommonApiResponse.<AuthUserDto>builder()
                .statusCode("2000")
                .data(responseDto)
                .message("userId 조회 성공")
                .build());
    }

    @Operation(
            summary = "GuestToken으로 userId 및 username 조회",
            description = "Authorization 헤더의 guest Bearer 토큰과 요청 UUID를 검증하고 UUID에 연결된 사용자 userId와 username을 반환합니다. 요청 본문의 UUID가 있으면 토큰의 UUID와 일치해야 하며, 만료된 토큰은 갱신하지 않습니다. guest refreshToken API를 사용해야 합니다."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "userId 조회 성공", useReturnTypeSchema = true),
            @ApiResponse(responseCode = "401", description = "토큰 만료 또는 유효하지 않은 토큰",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "404", description = "토큰 UUID에 해당하는 게스트 사용자를 찾을 수 없음",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @PostMapping("/get-guest-id")
    public ResponseEntity<CommonApiResponse<GuestUserDto>> getUserIdFromGuestToken(
            @RequestBody GuestIdRequestDto requestDto,
            HttpServletRequest request) {
        String authorizationHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authorizationHeader == null || !authorizationHeader.startsWith("Bearer ")) {
            return invalidGuestTokenResponse("Authorization Bearer 토큰이 필요합니다.");
        }

        String token = authorizationHeader.substring("Bearer ".length()).trim();
        String uuid = JwtUtil.getUUID(token);
        String requestUuid = requestDto != null ? requestDto.getUuid() : null;
        if (token.isEmpty() || uuid == null || JwtUtil.isExpired(token)
                || (requestUuid != null && !requestUuid.equals(uuid))) {
            return invalidGuestTokenResponse("게스트 토큰이 유효하지 않습니다.");
        }
        if (!userService.validUUID(uuid)) {
            GuestUserDto errorDto = GuestUserDto.builder().userId(0L).statusCd("4040").statusMsg("유효하지 않은 UUID입니다.").isGuestYn("N").isRefreshed("N").build();
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(
                    CommonApiResponse.<GuestUserDto>builder()
                            .statusCode("4040")
                            .data(errorDto)
                            .message("유효하지 않은 UUID입니다.")
                            .build()
            );
        }

        User findUser = userService.getUserByUUID(uuid).orElse(null);
        if (findUser == null) {
            GuestUserDto errorDto = GuestUserDto.builder().userId(0L).statusCd("4040").statusMsg("사용자가 존재하지 않습니다.").isGuestYn("N").isRefreshed("N").build();
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(
                    CommonApiResponse.<GuestUserDto>builder()
                            .statusCode("4040")
                            .data(errorDto)
                            .message("사용자가 존재하지 않습니다.")
                            .build()
            );
        }

        Long userId = findUser.getId();
        GuestUserDto responseDto = GuestUserDto.builder()
                .userId(userId)
                .uuId(uuid)
                .username(findUser.getUsername())
                .statusCd("2000")
                .statusMsg("success")
                .isGuestYn("Y")
                .guestToken(token)
                .isRefreshed("N")
                .build();

        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(CommonApiResponse.<GuestUserDto>builder()
                        .statusCode("2000")
                        .data(responseDto)
                        .message("userId 조회 성공")
                        .build());
    }

    private ResponseEntity<CommonApiResponse<GuestUserDto>> invalidGuestTokenResponse(String message) {
        GuestUserDto errorDto = GuestUserDto.builder()
                .userId(0L)
                .statusCd("4010")
                .statusMsg(message)
                .isGuestYn("N")
                .isRefreshed("N")
                .build();
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
                CommonApiResponse.<GuestUserDto>builder()
                        .statusCode("4010")
                        .data(errorDto)
                        .message(message)
                        .build()
        );
    }

    @Operation(
            summary = "AccessToken으로 사용자 상세 정보 조회",
            description = "Authorization 헤더에 JWT AccessToken을 'Bearer {token}' 형식으로 포함하여 로그인한 사용자의 상세 정보(userId, 이름, 이메일, 닉네임, 프로필 이미지 등)를 반환합니다.\n\n" +
                    "**사용 방법:**\n" +
                    "1. 로그인 API(/api/auth/v1/users/login)에서 accessToken을 받습니다.\n" +
                    "2. Swagger UI 우측 상단 'Authorize' 버튼 또는 아래 Authorization 헤더에 'Bearer {accessToken}' 형식으로 입력합니다.\n" +
                    "3. 예시: Bearer eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9..."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "사용자 정보 조회 성공", useReturnTypeSchema = true),
            @ApiResponse(responseCode = "401", description = "토큰 만료 또는 유효하지 않은 토큰",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "404", description = "사용자를 찾을 수 없음",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @GetMapping("/get-user-info")
    public ResponseEntity<CommonApiResponse<ChatParticipantUserDto>> getUserInfoFromAccessToken(
            @Parameter(
                    name = "Authorization",
                    description = "JWT AccessToken (형식: 'Bearer {token}')\n\n" +
                            "예시: Bearer eyJhbGc...Qssw5c\n\n" +
                            "주의사항:\n" +
                            "1. 로그인 API에서 받은 AccessToken을 복사합니다.\n" +
                            "2. 'Bearer ' 다음에 공백을 포함하여 입력합니다.\n" +
                            "3. 토큰이 만료되었으면 로그인하여 새 토큰을 받아야 합니다.",
                    required = true,
                    example = "Bearer eyJhbGc...Qssw5c"
            )
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorizationHeader) {
        String token = authorizationHeader.replace("Bearer ", "");

        if (JwtUtil.isExpired(token)) {
            log.info("토큰이 유효하지 않습니다.");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
                    CommonApiResponse.<ChatParticipantUserDto>builder()
                            .statusCode("4010")
                            .data(null)
                            .message("토큰이 유효하지 않거나 만료되었습니다.")
                            .build()
            );
        }

        Long userId = JwtUtil.getId(token);
        User findUser = userService.getUserById(userId).orElse(null);
        if (findUser == null) {
            log.info("사용자가 존재하지 않습니다. userId: {}", userId);
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(
                    CommonApiResponse.<ChatParticipantUserDto>builder()
                            .statusCode("4040")
                            .data(null)
                            .message("사용자가 존재하지 않습니다.")
                            .build()
            );
        }

        ChatParticipantUserDto responseDto = ChatParticipantUserDto.builder()
                .userId(findUser.getId())
                .username(findUser.getUsername())
                .email(findUser.getEmail())
                .nickname(findUser.getNickname())
                .imgUrl(findUser.getImgUrl())
                .phoneNumber(findUser.getPhoneNumber())
                .build();

        return ResponseEntity.ok(CommonApiResponse.<ChatParticipantUserDto>builder()
                .statusCode("2000")
                .data(responseDto)
                .message("사용자 정보 조회 성공")
                .build());
    }

    @Operation(
            summary = "userId로 사용자 정보 조회",
            description = "userId(PK)로 특정 사용자의 공개 프로필(사용자 ID, 이름, 프로필 이미지 URL)을 조회합니다. MSA 서비스 간 내부 호출에 사용됩니다."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "사용자 정보 조회 성공", useReturnTypeSchema = true),
            @ApiResponse(responseCode = "404", description = "해당 userId의 사용자를 찾을 수 없음",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @GetMapping("/userId={userId}")
    public ResponseEntity<CommonApiResponse<ChatParticipantPublicProfileDto>> getUserById(
            @PathVariable("userId") Long userId) {
        User findUser = userService.getUserById(userId).orElse(null);
        if (findUser == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(
                    CommonApiResponse.<ChatParticipantPublicProfileDto>builder()
                            .statusCode("4040")
                            .data(null)
                            .message("해당 사용자를 찾을 수 없습니다.")
                            .build()
            );
        }

        ChatParticipantPublicProfileDto responseDto = ChatParticipantPublicProfileDto.builder()
                .userId(findUser.getId())
                .username(findUser.getUsername())
                .imgUrl(findUser.getImgUrl())
                .build();

        return ResponseEntity.ok(CommonApiResponse.<ChatParticipantPublicProfileDto>builder()
                .statusCode("2000")
                .data(responseDto)
                .message("채팅 참여자 공개 정보 조회 성공")
                .build());
    }

    @Operation(
            summary = "랜덤 닉네임 생성",
            description = "무작위 닉네임을 생성하여 반환합니다. 회원가입 시 닉네임 추천에 사용됩니다."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "랜덤 닉네임 생성 성공", useReturnTypeSchema = true),
            @ApiResponse(responseCode = "500", description = "서버 오류",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @GetMapping("/create-random-username")
    public ResponseEntity<CommonApiResponse<RandomNicknameResponseDto>> createRandomUsername() {
        String randomUsername = userService.createRandomUsername();

        return ResponseEntity.ok(CommonApiResponse.<RandomNicknameResponseDto>builder()
                .statusCode("2000")
                .data(new RandomNicknameResponseDto(randomUsername))
                .message("랜덤 닉네임 생성 성공")
                .build());
    }

    @Operation(
            summary = "이메일 중복 여부 확인",
            description = "입력한 이메일이 이미 등록되어 있는지 확인합니다."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "이메일 중복 확인 성공", useReturnTypeSchema = true),
            @ApiResponse(responseCode = "400", description = "잘못된 요청 (이메일 미입력 등)",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "500", description = "서버 오류",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @PostMapping("/check-email-duplicate")
    public ResponseEntity<CommonApiResponse<CheckEmailDuplicateResponseDto>> checkEmailDuplicate(
            @RequestBody CheckEmailDuplicateRequestDto requestDto) {
        
        if (requestDto.getEmail() == null || requestDto.getEmail().trim().isEmpty()) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(
                    CommonApiResponse.<CheckEmailDuplicateResponseDto>builder()
                            .statusCode("4000")
                            .data(null)
                            .message("이메일을 입력해주세요.")
                            .build()
            );
        }

        boolean isDuplicate = userService.checkEmailDuplicate(requestDto.getEmail());

        CheckEmailDuplicateResponseDto responseDto = CheckEmailDuplicateResponseDto.builder()
                .email(requestDto.getEmail())
                .isDuplicate(isDuplicate)
                .build();

        String message = isDuplicate ? "이미 등록된 이메일입니다." : "사용 가능한 이메일입니다.";
        return ResponseEntity.ok(CommonApiResponse.<CheckEmailDuplicateResponseDto>builder()
                .statusCode("2000")
                .data(responseDto)
                .message(message)
                .build());
    }

    @Operation(
            summary = "비밀번호 검증",
            description = "Authorization 헤더의 JWT AccessToken을 파싱하여 사용자 정보를 추출하고, 입력한 비밀번호와 DB의 비밀번호를 비교합니다. 사용자 정보 수정 전 본인 확인에 사용됩니다."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "비밀번호 검증 완료", useReturnTypeSchema = true),
            @ApiResponse(responseCode = "401", description = "토큰 만료 또는 유효하지 않은 토큰",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "404", description = "사용자를 찾을 수 없음",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @PostMapping("/verify-password")
    public ResponseEntity<CommonApiResponse<VerifyPasswordResponseDto>> verifyPassword(
            @Parameter(
                    name = "Authorization",
                    description = "JWT AccessToken (형식: 'Bearer {token}')",
                    required = true,
                    example = "Bearer eyJhbGc...Qssw5c"
            )
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorizationHeader,
            @RequestBody VerifyPasswordRequestDto requestDto) {
        
        if (requestDto.getPassword() == null || requestDto.getPassword().isEmpty()) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(
                    CommonApiResponse.<VerifyPasswordResponseDto>builder()
                            .statusCode("4000")
                            .data(null)
                            .message("비밀번호를 입력해주세요.")
                            .build()
            );
        }

        String token = authorizationHeader.replace("Bearer ", "");

        if (JwtUtil.isExpired(token)) {
            log.info("토큰이 유효하지 않습니다.");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
                    CommonApiResponse.<VerifyPasswordResponseDto>builder()
                            .statusCode("4010")
                            .data(null)
                            .message("토큰이 유효하지 않거나 만료되었습니다.")
                            .build()
            );
        }

        Long userId = JwtUtil.getId(token);
        User findUser = userService.getUserById(userId).orElse(null);
        if (findUser == null) {
            log.info("사용자가 존재하지 않습니다. userId: {}", userId);
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(
                    CommonApiResponse.<VerifyPasswordResponseDto>builder()
                            .statusCode("4040")
                            .data(null)
                            .message("사용자가 존재하지 않습니다.")
                            .build()
            );
        }

        boolean isPasswordMatch = userService.verifyPassword(userId, requestDto.getPassword());
        VerifyPasswordResponseDto responseDto = VerifyPasswordResponseDto.builder()
                .userId(findUser.getId())
                .email(findUser.getEmail())
                .isPasswordMatch(isPasswordMatch)
                .build();

        String message = isPasswordMatch ? "비밀번호가 일치합니다." : "비밀번호가 일치하지 않습니다.";
        return ResponseEntity.ok(CommonApiResponse.<VerifyPasswordResponseDto>builder()
                .statusCode("2000")
                .data(responseDto)
                .message(message)
                .build());
    }

    @Operation(
            summary = "사용자 정보 수정",
            description = "Authorization 헤더의 JWT AccessToken을 파싱하여 사용자를 찾은 후, 닉네임, 전화번호, 비밀번호, 이미지 URL을 수정합니다. 수정 시 mdfyDate가 자동으로 업데이트됩니다."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "사용자 정보 수정 성공", useReturnTypeSchema = true),
            @ApiResponse(responseCode = "401", description = "토큰 만료 또는 유효하지 않은 토큰",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "404", description = "사용자를 찾을 수 없음",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "500", description = "서버 오류",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @PutMapping("/update-user-info")
    public ResponseEntity<CommonApiResponse<UpdateUserInfoResponseDto>> updateUserInfo(
            @Parameter(
                    name = "Authorization",
                    description = "JWT AccessToken (형식: 'Bearer {token}')",
                    required = true,
                    example = "Bearer eyJhbGc...Qssw5c"
            )
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorizationHeader,
            @RequestBody UpdateUserInfoRequestDto requestDto) {
        
        // requestDto 전체 null 체크
        if (requestDto == null) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(
                    CommonApiResponse.<UpdateUserInfoResponseDto>builder()
                            .statusCode("4000")
                            .data(null)
                            .message("요청 데이터가 비어있습니다.")
                            .build()
            );
        }

        String token = authorizationHeader.replace("Bearer ", "");

        if (JwtUtil.isExpired(token)) {
            log.info("토큰이 유효하지 않습니다.");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
                    CommonApiResponse.<UpdateUserInfoResponseDto>builder()
                            .statusCode("4010")
                            .data(null)
                            .message("토큰이 유효하지 않거나 만료되었습니다.")
                            .build()
            );
        }

        Long userId = JwtUtil.getId(token);
        User findUser = userService.getUserById(userId).orElse(null);
        if (findUser == null) {
            log.info("사용자가 존재하지 않습니다. userId: {}", userId);
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(
                    CommonApiResponse.<UpdateUserInfoResponseDto>builder()
                            .statusCode("4040")
                            .data(null)
                            .message("사용자가 존재하지 않습니다.")
                            .build()
            );
        }

        UpdateUserInfoResponseDto responseDto = userService.updateUserInfo(userId, requestDto);

        return ResponseEntity.ok(CommonApiResponse.<UpdateUserInfoResponseDto>builder()
                .statusCode("2000")
                .data(responseDto)
                .message("사용자 정보 수정 성공")
                .build());
    }

    @Operation(
            summary = "사용자 주소 정보 업데이트",
            description = "Authorization 헤더의 JWT AccessToken을 사용하여 사용자의 주소 정보(우편번호, 기본 주소, 상세 주소)를 업데이트합니다."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "주소 정보 업데이트 성공", useReturnTypeSchema = true),
            @ApiResponse(responseCode = "401", description = "토큰 만료 또는 유효하지 않은 토큰",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "404", description = "사용자를 찾을 수 없음",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @PutMapping("/update-address")
    public ResponseEntity<CommonApiResponse<UpdateUserAddressResponseDto>> updateUserAddress(
            HttpServletRequest request,
            @RequestBody UpdateUserAddressRequestDto requestDto) {
        
        String authorizationHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
        String token = authorizationHeader.replace("Bearer ", "");

        if (JwtUtil.isExpired(token)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
                    CommonApiResponse.<UpdateUserAddressResponseDto>builder()
                            .statusCode("4010")
                            .data(null)
                            .message("토큰이 만료되었습니다.")
                            .build()
            );
        }

        Long userId = JwtUtil.getId(token);
        User findUser = userService.getUserById(userId).orElse(null);
        if (findUser == null) {
            log.info("사용자가 존재하지 않습니다. userId: {}", userId);
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(
                    CommonApiResponse.<UpdateUserAddressResponseDto>builder()
                            .statusCode("4040")
                            .data(null)
                            .message("사용자가 존재하지 않습니다.")
                            .build()
            );
        }

        UpdateUserAddressResponseDto responseDto = userService.updateUserAddress(userId, requestDto);

        return ResponseEntity.ok(CommonApiResponse.<UpdateUserAddressResponseDto>builder()
                .statusCode("2000")
                .data(responseDto)
                .message("주소 정보 업데이트 성공")
                .build());
    }


    @Operation(
            summary = "사용자 username 변경",
            description = "Authorization 헤더의 Bearer JWT를 검증해 guestToken은 UUID, accessToken은 userId로 사용자를 찾고 필수 요청 본문의 username으로 변경합니다. username은 비어 있을 수 없으며 이미 사용 중인 이름은 변경할 수 없습니다."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "username 변경 성공",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "400", description = "요청 본문 또는 username이 유효하지 않음",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "유효하지 않거나 만료된 JWT",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "404", description = "토큰에 해당하는 사용자를 찾을 수 없음",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "409", description = "요청한 username이 이미 사용 중임",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "500", description = "서버 오류",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @PostMapping("/set-username")
    public ResponseEntity<CommonApiResponse<SetUsernameResponseDto>> setUsername(
            @Parameter(name = "Authorization", in = ParameterIn.HEADER,
                    description = "Bearer JWT accessToken 또는 guestToken", required = true,
                    example = "Bearer {JWT Token}")
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorizationHeader,
            HttpServletRequest request,
            @RequestBody SetUsernameRequestDto requestDto) {
        if (requestDto == null || requestDto.getUsername() == null || requestDto.getUsername().isBlank()) {
            throw new CustomException(ErrorCode.INVALID_INPUT_VALUE);
        }
        if (authorizationHeader == null || !authorizationHeader.startsWith("Bearer ")) {
            throw new CustomException(ErrorCode.UNAUTHORIZED);
        }

        String token = authorizationHeader.substring("Bearer ".length()).trim();
        if (token.isEmpty() || JwtUtil.isExpired(token)) {
            throw new CustomException(ErrorCode.UNAUTHORIZED);
        }

        User user;
        if (JwtUtil.hasUUID(token)) {
            String uuid = JwtUtil.getUUID(token);
            if (uuid == null || uuid.isBlank()) {
                throw new CustomException(ErrorCode.UNAUTHORIZED);
            }
            user = userService.getUserByUUID(uuid)
                    .orElseThrow(() -> new CustomException(ErrorCode.USER_NOT_FOUND));
        } else {
            user = jwtUtil.getAuthenticatedUser(request);
        }

        SetUsernameResponseDto responseDto = userService.updateUsername(user, requestDto.getUsername());
        return ResponseEntity.ok(CommonApiResponse.<SetUsernameResponseDto>builder()
                .statusCode("2000")
                .data(responseDto)
                .message("username 변경 성공")
                .build());
    }

    @Operation(
            summary = "게스트 세션 생성",
            description = "인증 없이 호출할 수 있으며 Request Body는 필요하지 않습니다. 첫 접속 시 새 게스트 사용자와 세션을 생성하고 UUID, 30분 guestToken, 30일 유휴/최대 180일 유효 refreshToken을 반환합니다. refreshToken 원문은 발급 응답에서만 제공되므로 안전한 저장소에 보관하세요."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "게스트 세션 생성 성공",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class),
                            examples = @io.swagger.v3.oas.annotations.media.ExampleObject(
                                    value = "{\"statusCode\":\"2000\",\"data\":{\"uuId\":\"123e4567-e89b-12d3-a456-426614174000\",\"guestToken\":\"<guestToken>\",\"refreshToken\":\"<refreshToken>\",\"guestTokenExpiresInSeconds\":1800,\"refreshTokenExpiresAt\":\"<ISO-8601 timestamp>\"},\"message\":\"게스트 세션 생성 성공\"}")),
                    headers = @io.swagger.v3.oas.annotations.headers.Header(
                            name = HttpHeaders.CACHE_CONTROL,
                            description = "no-store. 응답 자격증명을 캐시하지 마세요.")),
            @ApiResponse(responseCode = "500", description = "게스트 세션 생성 실패",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @PostMapping("/no-login/guest-sessions")
    public ResponseEntity<CommonApiResponse<GuestSessionResponseDto>> createGuestSession(
            HttpServletRequest request
    ) {
        AtomicReference<String> guestUuid = new AtomicReference<>();
        return userLogService.executeWithLogging(
                request,
                () -> resolvePersistedGuestUserId(guestUuid.get()),
                "/api/auth/v1/users/no-login/guest-sessions",
                () -> {
                    GuestSessionResponseDto responseDto = userService.createGuestSession();
                    guestUuid.set(responseDto.getUuId());
                    return ResponseEntity.status(HttpStatus.CREATED)
                            .header(HttpHeaders.CACHE_CONTROL, "no-store")
                            .body(CommonApiResponse.<GuestSessionResponseDto>builder()
                                    .statusCode("2000")
                                    .data(responseDto)
                                    .message("게스트 세션 생성 성공")
                                    .build());
                },
                response -> response.getStatusCode().value()
        );
    }

    @Operation(
            summary = "guestToken 및 refreshToken 갱신",
            description = "인증 헤더와 UUID 대신 Request Body의 refreshToken으로 인증합니다. 유효한 refreshToken을 검증하고 회전 방식으로 새 guestToken과 refreshToken을 발급합니다. 기존 refreshToken은 즉시 무효화됩니다. UUID만으로는 세션을 갱신할 수 없습니다."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "게스트 토큰 갱신 성공",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class),
                            examples = @io.swagger.v3.oas.annotations.media.ExampleObject(
                                    value = "{\"statusCode\":\"2000\",\"data\":{\"uuId\":\"123e4567-e89b-12d3-a456-426614174000\",\"guestToken\":\"<새 guestToken>\",\"refreshToken\":\"<새 refreshToken>\",\"guestTokenExpiresInSeconds\":1800,\"refreshTokenExpiresAt\":\"<ISO-8601 timestamp>\"},\"message\":\"게스트 토큰 갱신 성공\"}")),
                    headers = @io.swagger.v3.oas.annotations.headers.Header(
                            name = HttpHeaders.CACHE_CONTROL,
                            description = "no-store. 응답 자격증명을 캐시하지 마세요.")),
            @ApiResponse(responseCode = "400", description = "refreshToken 누락",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "유효하지 않거나 만료·폐기·회전되어 이미 사용된 refreshToken",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @PostMapping("/no-login/guest-sessions/refresh")
    public ResponseEntity<CommonApiResponse<GuestSessionResponseDto>> refreshGuestSession(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    description = "현재 보유한 refreshToken. 갱신 성공 시 이 값은 즉시 무효화됩니다.",
                    required = true,
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = GuestSessionRefreshRequestDto.class),
                            examples = @io.swagger.v3.oas.annotations.media.ExampleObject(
                                    value = "{\"refreshToken\":\"<저장된 refreshToken>\"}")))
            @RequestBody(required = false) GuestSessionRefreshRequestDto requestDto,
            HttpServletRequest request
    ) {
        AtomicReference<String> guestUuid = new AtomicReference<>();
        return userLogService.executeWithLogging(
                request,
                () -> resolvePersistedGuestUserId(guestUuid.get()),
                "/api/auth/v1/users/no-login/guest-sessions/refresh",
                () -> {
                    GuestSessionResponseDto responseDto = userService.refreshGuestSession(
                            requestDto == null ? null : requestDto.getRefreshToken());
                    guestUuid.set(responseDto.getUuId());
                    return ResponseEntity.ok()
                            .header(HttpHeaders.CACHE_CONTROL, "no-store")
                            .body(CommonApiResponse.<GuestSessionResponseDto>builder()
                                    .statusCode("2000")
                                    .data(responseDto)
                                    .message("게스트 토큰 갱신 성공")
                                    .build());
                },
                response -> response.getStatusCode().value()
        );
    }

    @Operation(
            summary = "기존 게스트의 refreshToken 등록",
            description = "기존 클라이언트 전환용 API입니다. Authorization의 아직 유효한 guestToken과 Request Body의 동일한 UUID를 함께 검증한 뒤 refreshToken을 등록하고 새 guestToken을 발급합니다. UUID만으로는 호출할 수 없으며 만료된 guestToken은 등록할 수 없습니다."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "기존 게스트 세션 등록 성공",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class),
                            examples = @io.swagger.v3.oas.annotations.media.ExampleObject(
                                    value = "{\"statusCode\":\"2000\",\"data\":{\"uuId\":\"123e4567-e89b-12d3-a456-426614174000\",\"guestToken\":\"<새 guestToken>\",\"refreshToken\":\"<새 refreshToken>\",\"guestTokenExpiresInSeconds\":1800,\"refreshTokenExpiresAt\":\"<ISO-8601 timestamp>\"},\"message\":\"기존 게스트 세션 등록 성공\"}"))),
            @ApiResponse(responseCode = "400", description = "UUID 누락",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "유효하지 않거나 만료된 guestToken 또는 UUID 불일치",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @PostMapping("/no-login/guest-sessions/upgrade")
    public ResponseEntity<CommonApiResponse<GuestSessionResponseDto>> upgradeGuestSession(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    description = "기존 guestToken에 포함된 UUID. Authorization 토큰과 반드시 일치해야 합니다.",
                    required = true,
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = GuestIdRequestDto.class),
                            examples = @io.swagger.v3.oas.annotations.media.ExampleObject(
                                    value = "{\"uuid\":\"123e4567-e89b-12d3-a456-426614174000\"}")))
            @RequestBody(required = false) GuestIdRequestDto requestDto,
            @Parameter(
                    name = HttpHeaders.AUTHORIZATION,
                    in = ParameterIn.HEADER,
                    description = "같은 UUID를 포함하며 아직 만료되지 않은 기존 guestToken",
                    required = true,
                    example = "Bearer <유효한 guestToken>")
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorizationHeader,
            HttpServletRequest request
    ) {
        String guestToken = authorizationHeader != null && authorizationHeader.startsWith("Bearer ")
                ? authorizationHeader.substring("Bearer ".length()).trim()
                : null;
        AtomicReference<String> guestUuid = new AtomicReference<>();
        return userLogService.executeWithLogging(
                request,
                () -> resolvePersistedGuestUserId(guestUuid.get()),
                "/api/auth/v1/users/no-login/guest-sessions/upgrade",
                () -> {
                    GuestSessionResponseDto responseDto = userService.upgradeGuestSession(
                            requestDto == null ? null : requestDto.getUuid(),
                            guestToken);
                    guestUuid.set(responseDto.getUuId());
                    return ResponseEntity.ok()
                            .header(HttpHeaders.CACHE_CONTROL, "no-store")
                            .body(CommonApiResponse.<GuestSessionResponseDto>builder()
                                    .statusCode("2000")
                                    .data(responseDto)
                                    .message("기존 게스트 세션 등록 성공")
                                    .build());
                },
                response -> response.getStatusCode().value()
        );
    }

    @Operation(
            summary = "게스트 세션 폐기",
            description = "인증 없이 Request Body의 refreshToken으로 해당 게스트 세션을 폐기합니다. 폐기 이후 해당 비밀값으로는 갱신할 수 없습니다."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "게스트 세션 폐기 성공",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "400", description = "refreshToken 누락",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "유효하지 않거나 이미 폐기된 refreshToken",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @PostMapping("/no-login/guest-sessions/revoke")
    public ResponseEntity<CommonApiResponse<Void>> revokeGuestSession(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    description = "폐기할 현재 refreshToken",
                    required = true,
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = GuestSessionRefreshRequestDto.class),
                            examples = @io.swagger.v3.oas.annotations.media.ExampleObject(
                                    value = "{\"refreshToken\":\"<저장된 refreshToken>\"}")))
            @RequestBody(required = false) GuestSessionRefreshRequestDto requestDto,
            HttpServletRequest request
    ) {
        AtomicReference<String> guestUuid = new AtomicReference<>();
        return userLogService.executeWithLogging(
                request,
                () -> resolvePersistedGuestUserId(guestUuid.get()),
                "/api/auth/v1/users/no-login/guest-sessions/revoke",
                () -> {
                    guestUuid.set(userService.revokeGuestSession(
                            requestDto == null ? null : requestDto.getRefreshToken()));
                    return ResponseEntity.ok(CommonApiResponse.<Void>builder()
                            .statusCode("2000")
                            .data(null)
                            .message("게스트 세션 폐기 성공")
                            .build());
                },
                response -> response.getStatusCode().value()
        );
    }

    private String resolvePersistedGuestUserId(String uuid) {
        if (uuid == null || uuid.isBlank()) {
            return null;
        }
        return userService.getUserByUUID(uuid)
                .map(User::getId)
                .map(String::valueOf)
                .orElse(null);
    }

    @Operation(
            summary = "게스트 토큰 발급 (이전 버전)",
            description = "하위 호환용 API이며 refreshToken을 발급하지 않습니다. 신규 클라이언트는 POST /no-login/guest-sessions를 사용하세요."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "이전 방식의 게스트 토큰 발급 성공",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @Deprecated
    @GetMapping("/no-login/get-guest-token")
    public ResponseEntity<CommonApiResponse<ChatGuestTokenInfoDto>> getGuestTokenWithNoLogin() {
        ChatGuestTokenInfoDto responseDto = userService.issueGuestToken();

        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(CommonApiResponse.<ChatGuestTokenInfoDto>builder()
                        .statusCode("2000")
                        .data(responseDto)
                        .message("게스트 토큰 생성 성공")
                        .build());
    }

    @Operation(
            summary = "토큰 유형 확인",
            description = "Authorization 헤더 인증 없이 요청 본문의 guestToken으로 토큰 유형을 확인합니다. " +
                    "유효한 게스트 토큰은 isGuestYn=Y, 유효한 AccessToken은 isGuestYn=N으로 반환하며, " +
                    "토큰이 없거나 유효하지 않은 경우 401을 반환합니다."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "토큰 유형 확인 성공",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "유효하지 않거나 만료된 AccessToken",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "404", description = "게스트 사용자를 찾을 수 없음",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @PostMapping("/no-login/is-guest-token")
    public ResponseEntity<CommonApiResponse<GuestYnDto>> getIsGuestTokenYn(
            @RequestBody GuestCheckRequestDto requestDto){
        if (requestDto == null || requestDto.getGuestToken() == null || requestDto.getGuestToken().isBlank()) {
            return invalidGuestTokenResponse();
        }

        String token = requestDto.getGuestToken();
        boolean hasUUID = JwtUtil.hasUUID(token);
        if (!hasUUID) {
            if (JwtUtil.isExpired(token)) {
                return invalidGuestTokenResponse();
            }

            Long userId;
            try {
                userId = JwtUtil.getId(token);
            } catch (NumberFormatException e) {
                return invalidGuestTokenResponse();
            }
            if (userId == null || userId <= 0) {
                return invalidGuestTokenResponse();
            }

            GuestYnDto responseDto = GuestYnDto.builder()
                    .isGuestYn("N")
                    .build();
            return ResponseEntity.ok(CommonApiResponse.<GuestYnDto>builder()
                    .statusCode("2000")
                    .data(responseDto)
                    .message("일반 AccessToken입니다.")
                    .build());
        }

        String uuid = JwtUtil.getUUID(token);
        User findUser = userService.getUserByUUID(uuid).orElse(null);
        if (findUser == null) {
            log.info("사용자가 존재하지 않습니다. uuid: {}", uuid);
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(
                    CommonApiResponse.<GuestYnDto>builder()
                            .statusCode("4040")
                            .data(null)
                            .message("사용자가 존재하지 않습니다.")
                            .build()
            );
        }
        GuestYnDto responseDto = GuestYnDto.builder()
                .isGuestYn("Y")
                .build();

        return ResponseEntity.ok(CommonApiResponse.<GuestYnDto>builder()
                .statusCode("2000")
                .data(responseDto)
                .message("게스트 여부 조회 성공")
                .build());
    }

    private ResponseEntity<CommonApiResponse<GuestYnDto>> invalidGuestTokenResponse() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
                CommonApiResponse.<GuestYnDto>builder()
                        .statusCode("4010")
                        .data(null)
                        .message("토큰이 유효하지 않거나 만료되었습니다.")
                        .build()
        );
    }

}
