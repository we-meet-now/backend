package com.wemeetnow.auth_service.controller;

import com.wemeetnow.auth_service.config.jwt.JwtUtil;
import com.wemeetnow.auth_service.domain.UserLog;
import com.wemeetnow.auth_service.domain.enums.ErrorCode;
import com.wemeetnow.auth_service.dto.MiddleCraftCreateRequestDto;
import com.wemeetnow.auth_service.dto.MiddleCraftDetailResponseDto;
import com.wemeetnow.auth_service.dto.MiddleCraftResponseDto;
import com.wemeetnow.auth_service.exception.CustomException;
import com.wemeetnow.auth_service.service.MiddleCraftService;
import com.wemeetnow.auth_service.service.UserLogPersistenceService;
import com.wemeetnow.auth_service.service.UserLogService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MiddleCraftControllerTest {
    private MiddleCraftService middleCraftService;
    private UserLogPersistenceService userLogPersistenceService;
    private JwtUtil jwtUtil;
    private MiddleCraftController controller;

    @BeforeEach
    void setUp() {
        middleCraftService = mock(MiddleCraftService.class);
        userLogPersistenceService = mock(UserLogPersistenceService.class);
        jwtUtil = mock(JwtUtil.class);
        controller = new MiddleCraftController(
                middleCraftService,
                new UserLogService(userLogPersistenceService),
                jwtUtil,
                mock(SimpMessagingTemplate.class)
        );
    }

    @Test
    void createsSharedSpaceAndReturnsCraftId() {
        UUID craftId = UUID.randomUUID();
        MiddleCraftDetailResponseDto detail = MiddleCraftDetailResponseDto.builder()
                .craft(MiddleCraftResponseDto.builder().craftId(craftId).build())
                .starts(List.of())
                .build();
        when(middleCraftService.create(
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.isNull()
        ))
                .thenReturn(detail);

        var response = controller.create(
                MiddleCraftCreateRequestDto.builder().build(),
                new MockHttpServletRequest()
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody().getStatusCode()).isEqualTo("2000");
        assertThat(response.getBody().getData().getCraft().getCraftId()).isEqualTo(craftId);
    }

    @Test
    void logsCreatorUserIdAndCreatedResponseStatus() {
        UUID craftId = UUID.randomUUID();
        String creatorKey = "user:42";
        MiddleCraftDetailResponseDto detail = MiddleCraftDetailResponseDto.builder()
                .craft(MiddleCraftResponseDto.builder().craftId(craftId).build())
                .starts(List.of())
                .build();
        when(jwtUtil.getOptionalParticipantKey(org.mockito.ArgumentMatchers.any()))
                .thenReturn(creatorKey);
        when(jwtUtil.getPersistedUserId(org.mockito.ArgumentMatchers.any())).thenReturn("42");
        when(middleCraftService.create(
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.eq(creatorKey)
        ))
                .thenReturn(detail);

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/middle-crafts");
        request.addHeader("Authorization", "Bearer token");
        var response = controller.create(MiddleCraftCreateRequestDto.builder().build(), request);

        ArgumentCaptor<UserLog> logCaptor = ArgumentCaptor.forClass(UserLog.class);
        org.mockito.Mockito.verify(userLogPersistenceService).insert(logCaptor.capture());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(logCaptor.getValue().getInpUserId()).isEqualTo("42");
        assertThat(logCaptor.getValue().getResponseStatus()).isEqualTo(201);
    }

    @Test
    void logsDeniedParticipantRemovalWithPersistedUserId() {
        UUID craftId = UUID.randomUUID();
        UUID startId = UUID.randomUUID();
        when(jwtUtil.getParticipantKey(org.mockito.ArgumentMatchers.any()))
                .thenReturn("guest:other");
        when(jwtUtil.getPersistedUserId(org.mockito.ArgumentMatchers.any())).thenReturn("57");
        org.mockito.Mockito.doThrow(new CustomException(ErrorCode.MIDDLE_START_NOT_FOUND))
                .when(middleCraftService)
                .deleteStart(craftId, startId, "guest:other");

        MockHttpServletRequest request = new MockHttpServletRequest(
                "DELETE",
                "/middle-crafts/" + craftId + "/starts/" + startId
        );
        request.addHeader("Authorization", "Bearer token");

        assertThatThrownBy(() -> controller.deleteStart(craftId.toString(), startId.toString(), request))
                .isInstanceOf(CustomException.class);

        ArgumentCaptor<UserLog> logCaptor = ArgumentCaptor.forClass(UserLog.class);
        org.mockito.Mockito.verify(userLogPersistenceService).insert(logCaptor.capture());
        assertThat(logCaptor.getValue().getInpUserId()).isEqualTo("57");
        assertThat(logCaptor.getValue().getResponseStatus()).isEqualTo(404);
    }

    @Test
    void rejectsMalformedCraftIdBeforeCallingService() {
        assertThatThrownBy(() -> controller.get("not-a-uuid", new MockHttpServletRequest()))
                .isInstanceOf(com.wemeetnow.auth_service.exception.CustomException.class);
    }
}
