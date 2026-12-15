package com.wemeetnow.auth_service.controller;

import com.wemeetnow.auth_service.domain.enums.ErrorCode;
import com.wemeetnow.auth_service.config.jwt.JwtUtil;
import com.wemeetnow.auth_service.dto.CommonApiResponse;
import com.wemeetnow.auth_service.dto.MiddleCraftCreateRequestDto;
import com.wemeetnow.auth_service.dto.MiddleCraftDetailResponseDto;
import com.wemeetnow.auth_service.dto.MiddleCraftEventDto;
import com.wemeetnow.auth_service.dto.MiddleCraftResponseDto;
import com.wemeetnow.auth_service.dto.MiddleCraftUpdateRequestDto;
import com.wemeetnow.auth_service.dto.MiddleStartRequestDto;
import com.wemeetnow.auth_service.dto.MiddleStartResponseDto;
import com.wemeetnow.auth_service.exception.CustomException;
import com.wemeetnow.auth_service.service.MiddleCraftService;
import com.wemeetnow.auth_service.service.UserLogService;
import com.wemeetnow.auth_service.repository.UserRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/auth/v1/users/no-login/middle-crafts")
public class MiddleCraftController {
    private static final String BASE_ENDPOINT = "/api/auth/v1/users/no-login/middle-crafts";

    private final MiddleCraftService middleCraftService;
    private final UserLogService userLogService;
    private final JwtUtil jwtUtil;
    private final UserRepository userRepository;
    private final SimpMessagingTemplate messagingTemplate;

    @Operation(
            summary = "중간위치 공유 공간 생성",
            description = "로그인 없이 공유 공간을 생성하고 craftId를 반환합니다. start가 포함되면 생성자의 출발지까지 함께 저장합니다."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "공유 공간 생성 성공",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "400", description = "출발지 입력값이 올바르지 않음",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @PostMapping
    public ResponseEntity<CommonApiResponse<MiddleCraftDetailResponseDto>> create(
            @RequestBody(required = false) MiddleCraftCreateRequestDto request,
            HttpServletRequest httpRequest
    ) {
        MiddleCraftCreateRequestDto safeRequest = request == null
                ? MiddleCraftCreateRequestDto.builder().build()
                : request;
        return logged(httpRequest, BASE_ENDPOINT, () -> ResponseEntity.status(HttpStatus.CREATED)
                .body(success(middleCraftService.create(safeRequest), "공유 공간이 생성되었습니다.")));
    }

    @Operation(
            summary = "중간위치 공유 공간 조회",
            description = "유효한 회원 access_token 또는 guest_token으로 craftId의 공유 공간과 참여자들의 출발지 정보를 조회합니다. 응답의 mine으로 현재 사용자의 입력 여부를 확인할 수 있습니다."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "공유 공간 조회 성공",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "404", description = "공유 공간을 찾을 수 없음",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @GetMapping("/{craftId}")
    public ResponseEntity<CommonApiResponse<MiddleCraftDetailResponseDto>> get(
            @Parameter(description = "공유 공간 식별자", required = true)
            @PathVariable String craftId,
            HttpServletRequest httpRequest
    ) {
        UUID id = parseUuid(craftId);
        String participantKey = resolveParticipantKey(httpRequest);
        return logged(httpRequest, BASE_ENDPOINT + "/" + craftId, () -> ResponseEntity.ok()
                .body(success(middleCraftService.get(id, participantKey), "공유 공간을 조회했습니다.")));
    }

    @Operation(
            summary = "중간위치 공유 공간 수정",
            description = "craftId의 목적지 후보 정보를 수정합니다. 로그인 없이 craftId를 가진 호출자가 수정할 수 있습니다."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "공유 공간 수정 성공",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "404", description = "공유 공간을 찾을 수 없음",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @PutMapping("/{craftId}")
    public ResponseEntity<CommonApiResponse<MiddleCraftResponseDto>> update(
            @PathVariable String craftId,
            @RequestBody MiddleCraftUpdateRequestDto request,
            HttpServletRequest httpRequest
    ) {
        UUID id = parseUuid(craftId);
        return logged(httpRequest, BASE_ENDPOINT + "/" + craftId, () -> ResponseEntity.ok()
                .body(success(middleCraftService.update(id, request), "공유 공간을 수정했습니다.")));
    }

    @Operation(
            summary = "중간위치 공유 공간 삭제",
            description = "craftId와 그 공간에 연결된 모든 출발지 정보를 삭제합니다."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "공유 공간 삭제 성공",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "404", description = "공유 공간을 찾을 수 없음",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @DeleteMapping("/{craftId}")
    public ResponseEntity<CommonApiResponse<Void>> delete(
            @PathVariable String craftId,
            HttpServletRequest httpRequest
    ) {
        UUID id = parseUuid(craftId);
        return logged(httpRequest, BASE_ENDPOINT + "/" + craftId, () -> {
            middleCraftService.delete(id);
            return ResponseEntity.ok().body(success(null, "공유 공간을 삭제했습니다."));
        });
    }

    @Operation(
            summary = "공유 공간에 출발지 추가",
            description = "craftId에 참여자의 닉네임과 출발지 정보를 추가합니다. 최대 10명까지 입력할 수 있습니다."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "출발지 추가 성공",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "400", description = "입력값이 올바르지 않거나 참여자 수 초과",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "404", description = "공유 공간을 찾을 수 없음",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @PostMapping("/{craftId}/starts")
    public ResponseEntity<CommonApiResponse<MiddleStartResponseDto>> createStart(
            @PathVariable String craftId,
            @RequestBody MiddleStartRequestDto request,
            HttpServletRequest httpRequest
    ) {
        UUID id = parseUuid(craftId);
        String participantKey = resolveParticipantKey(httpRequest);
        return logged(httpRequest, BASE_ENDPOINT + "/" + craftId + "/starts", () -> {
            MiddleStartResponseDto response = middleCraftService.createStart(id, request, participantKey);
            publishStartEvent("START_CREATED", id, response.getStartId());
            return ResponseEntity.status(HttpStatus.CREATED)
                    .body(success(response, "출발지 정보가 추가되었습니다."));
        });
    }

    @Operation(
            summary = "공유 공간 출발지 수정",
            description = "craftId에 연결된 startId 출발지 정보를 수정합니다."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "출발지 수정 성공",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "404", description = "출발지 또는 공유 공간을 찾을 수 없음",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @PutMapping("/{craftId}/starts/{startId}")
    public ResponseEntity<CommonApiResponse<MiddleStartResponseDto>> updateStart(
            @PathVariable String craftId,
            @PathVariable String startId,
            @RequestBody MiddleStartRequestDto request,
            HttpServletRequest httpRequest
    ) {
        UUID craftUuid = parseUuid(craftId);
        UUID startUuid = parseUuid(startId);
        String participantKey = resolveParticipantKey(httpRequest);
        return logged(httpRequest, BASE_ENDPOINT + "/" + craftId + "/starts/" + startId, () -> {
            MiddleStartResponseDto response =
                    middleCraftService.updateStart(craftUuid, startUuid, request, participantKey);
            publishStartEvent("START_UPDATED", craftUuid, response.getStartId());
            return ResponseEntity.ok().body(success(response, "출발지 정보를 수정했습니다."));
        });
    }

    @Operation(
            summary = "공유 공간 출발지 삭제",
            description = "craftId에 연결된 startId 출발지 정보를 삭제합니다."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "출발지 삭제 성공",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "404", description = "출발지 또는 공유 공간을 찾을 수 없음",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @DeleteMapping("/{craftId}/starts/{startId}")
    public ResponseEntity<CommonApiResponse<Void>> deleteStart(
            @PathVariable String craftId,
            @PathVariable String startId,
            HttpServletRequest httpRequest
    ) {
        UUID craftUuid = parseUuid(craftId);
        UUID startUuid = parseUuid(startId);
        String participantKey = resolveParticipantKey(httpRequest);
        return logged(httpRequest, BASE_ENDPOINT + "/" + craftId + "/starts/" + startId, () -> {
            middleCraftService.deleteStart(craftUuid, startUuid, participantKey);
            publishStartEvent("START_DELETED", craftUuid, startUuid);
            return ResponseEntity.ok().body(success(null, "출발지 정보를 삭제했습니다."));
        });
    }

    private void publishStartEvent(String type, UUID craftId, UUID startId) {
        messagingTemplate.convertAndSend(
                "/topic/middle-crafts/" + craftId,
                new MiddleCraftEventDto(type, craftId, startId)
        );
    }

    private UUID parseUuid(String value) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException exception) {
            throw new CustomException(ErrorCode.INVALID_INPUT_VALUE);
        }
    }

    private String resolveParticipantKey(HttpServletRequest request) {
            String authorization = request.getHeader("Authorization");
            if (authorization == null || !authorization.startsWith("Bearer ")) {
                throw new CustomException(ErrorCode.UNAUTHORIZED);
            }

            String token = authorization.substring("Bearer ".length()).trim();
            if (token.isEmpty() || JwtUtil.isExpired(token)) {
                throw new CustomException(ErrorCode.UNAUTHORIZED);
            }

            if (JwtUtil.hasUUID(token)) {
                String uuid = JwtUtil.getUUID(token);
                if (uuid == null || userRepository.findByUuid(uuid).isEmpty()) {
                    throw new CustomException(ErrorCode.UNAUTHORIZED);
                }
                return "guest:" + uuid;
            }

            return "user:" + jwtUtil.getAuthenticatedUser(request).getId();
        }

    private <T> ResponseEntity<CommonApiResponse<T>> logged(
            HttpServletRequest request,
            String endpoint,
            java.util.function.Supplier<ResponseEntity<CommonApiResponse<T>>> action
    ) {
        AtomicReference<String> ignoredUserId = new AtomicReference<>();
        return userLogService.executeWithLogging(
                request,
                ignoredUserId::get,
                endpoint,
                action,
                response -> response.getStatusCode().value()
        );
    }

    private <T> CommonApiResponse<T> success(T data, String message) {
        return CommonApiResponse.<T>builder()
                .statusCode("2000")
                .data(data)
                .message(message)
                .build();
    }
}
