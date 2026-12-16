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
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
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

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/auth/v1/users/no-login/middle-crafts")
public class MiddleCraftController {
    private static final String BASE_ENDPOINT = "/api/auth/v1/users/no-login/middle-crafts";

    private final MiddleCraftService middleCraftService;
    private final UserLogService userLogService;
    private final JwtUtil jwtUtil;
    private final SimpMessagingTemplate messagingTemplate;

    @Operation(
            summary = "중간위치 공유 공간 생성",
            description = "로그인 없이 공유 공간을 생성하고 craftId를 반환합니다. 유효한 회원 또는 게스트 토큰이 있으면 생성자로 저장하며, start가 포함되면 생성자의 출발지도 함께 저장합니다. 인증 헤더가 없으면 생성자 권한은 부여되지 않습니다."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "공유 공간 생성 성공",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "400", description = "출발지 입력값이 올바르지 않음",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class))),
            @ApiResponse(responseCode = "401", description = "인증 헤더가 유효하지 않음",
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
        return logged(httpRequest, BASE_ENDPOINT, () -> {
            String creatorParticipantKey = jwtUtil.getOptionalParticipantKey(httpRequest);
            return ResponseEntity.status(HttpStatus.CREATED)
                    .body(success(
                            middleCraftService.create(safeRequest, creatorParticipantKey),
                            "공유 공간이 생성되었습니다."
                    ));
        });
    }

    @Operation(
            summary = "중간위치 공유 공간 조회",
            description = "유효한 회원 access_token 또는 guest_token으로 craftId의 공유 공간과 참여자들의 출발지 정보를 조회합니다. 응답의 mine으로 현재 사용자의 입력 여부를, craft.isCreator로 공유 공간 생성자 여부를 확인할 수 있습니다."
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
        String participantKey = jwtUtil.getParticipantKey(httpRequest);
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
        String participantKey = jwtUtil.getParticipantKey(httpRequest);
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
        String participantKey = jwtUtil.getParticipantKey(httpRequest);
        return logged(httpRequest, BASE_ENDPOINT + "/" + craftId + "/starts/" + startId, () -> {
            MiddleStartResponseDto response =
                    middleCraftService.updateStart(craftUuid, startUuid, request, participantKey);
            publishStartEvent("START_UPDATED", craftUuid, response.getStartId());
            return ResponseEntity.ok().body(success(response, "출발지 정보를 수정했습니다."));
        });
    }

    @Operation(
            summary = "공유 공간 참여자 퇴장 / 출발지 삭제",
            description = """
                    지정한 공유 공간에서 참여자의 출발지 정보를 삭제합니다. 별도의 요청 본문은 없습니다.

                    **인증**: `Authorization: Bearer <회원 access_token 또는 guest_token>`이 필요합니다.
                    Swagger UI에서는 **Authorize**에 토큰 값만 입력합니다.

                    **권한**
                    - 공유 공간 생성자는 다른 참여자 또는 본인의 출발지를 삭제할 수 있습니다.
                    - 일반 참여자는 본인의 출발지만 삭제할 수 있습니다. 다른 참여자의 정보를 삭제하려 하면 404가 반환됩니다.
                    - 생성자 정보가 없는 기존 공유 공간은 저장된 참여자 중 가장 먼저 등록된 유효한 식별자를 생성자로 판단합니다.

                    `craftId`와 삭제할 참여자의 `startId`는 공유 공간 조회
                    `GET /api/auth/v1/users/no-login/middle-crafts/{craftId}`의 응답에서 확인할 수 있습니다.
                    같은 응답의 `craft.isCreator`는 현재 호출자가 생성자인지, 각 출발지의 `mine`은 본인 정보인지를 나타냅니다.

                    **예시**: 생성자가 `craftId=489d06a8-fb18-4bd3-aa2e-44129e3349a3`인 공간의
                    다른 참여자 `startId=123e4567-e89b-12d3-a456-426614174000`을 삭제하려면:
                    ```http
                    DELETE /api/auth/v1/users/no-login/middle-crafts/489d06a8-fb18-4bd3-aa2e-44129e3349a3/starts/123e4567-e89b-12d3-a456-426614174000
                    Authorization: Bearer <생성자의 토큰>
                    ```

                    성공 시 `/topic/middle-crafts/{craftId}`로 `START_DELETED` 이벤트가 발행됩니다.
                    삭제는 영구 차단이 아니므로 참여자는 다시 입장할 수 있습니다.
                    현재 현황 페이지에서는 퇴장된 사용자가 새로고침해도 자동으로 다시 등록될 수 있습니다.
                    """,
            security = @SecurityRequirement(name = "middleCraftBearer")
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "출발지 삭제 성공",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = CommonApiResponse.class),
                            examples = @ExampleObject(value = """
                                    {"statusCode":"2000","data":null,"message":"출발지 정보를 삭제했습니다."}
                                    """))),
            @ApiResponse(responseCode = "400", description = "craftId 또는 startId가 올바른 UUID 형식이 아님",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = CommonApiResponse.class),
                            examples = @ExampleObject(value = """
                                    {"statusCode":"4000","data":null,"message":"유효하지 않은 입력값입니다."}
                                    """))),
            @ApiResponse(responseCode = "401", description = "유효한 회원 access_token 또는 guest_token이 필요함",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = CommonApiResponse.class),
                            examples = @ExampleObject(value = """
                                    {"statusCode":"4010","data":null,"message":"유효한 사용자 인증이 필요합니다."}
                                    """))),
            @ApiResponse(responseCode = "404", description = "출발지 또는 공유 공간이 없거나 삭제 권한이 없음",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = CommonApiResponse.class),
                            examples = {
                                    @ExampleObject(name = "공유 공간 없음", value = """
                                            {"statusCode":"4043","data":null,"message":"공유 공간을 찾을 수 없습니다."}
                                            """),
                                    @ExampleObject(name = "출발지 없음 또는 권한 없음", value = """
                                            {"statusCode":"4044","data":null,"message":"출발지 정보를 찾을 수 없습니다."}
                                            """)
                            })),
            @ApiResponse(responseCode = "500", description = "서버 오류",
                    content = @Content(schema = @Schema(implementation = CommonApiResponse.class)))
    })
    @DeleteMapping("/{craftId}/starts/{startId}")
    public ResponseEntity<CommonApiResponse<Void>> deleteStart(
            @Parameter(description = "삭제할 참여자가 속한 공유 공간의 UUID", required = true,
                    example = "489d06a8-fb18-4bd3-aa2e-44129e3349a3")
            @PathVariable String craftId,
            @Parameter(description = "삭제할 참여자의 출발지 UUID (참여자 조회 응답의 startId)", required = true,
                    example = "123e4567-e89b-12d3-a456-426614174000")
            @PathVariable String startId,
            HttpServletRequest httpRequest
    ) {
        UUID craftUuid = parseUuid(craftId);
        UUID startUuid = parseUuid(startId);
        return logged(httpRequest, BASE_ENDPOINT + "/" + craftId + "/starts/" + startId, () -> {
            String participantKey = jwtUtil.getParticipantKey(httpRequest);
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

    private <T> ResponseEntity<CommonApiResponse<T>> logged(
            HttpServletRequest request,
            String endpoint,
            java.util.function.Supplier<ResponseEntity<CommonApiResponse<T>>> action
    ) {
        return userLogService.executeWithLogging(
                request,
                () -> jwtUtil.getPersistedUserId(request),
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
