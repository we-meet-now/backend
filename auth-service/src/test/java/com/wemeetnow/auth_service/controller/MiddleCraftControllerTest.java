package com.wemeetnow.auth_service.controller;

import com.wemeetnow.auth_service.dto.MiddleCraftCreateRequestDto;
import com.wemeetnow.auth_service.dto.MiddleCraftDetailResponseDto;
import com.wemeetnow.auth_service.dto.MiddleCraftResponseDto;
import com.wemeetnow.auth_service.config.jwt.JwtUtil;
import com.wemeetnow.auth_service.repository.UserRepository;
import com.wemeetnow.auth_service.service.MiddleCraftService;
import com.wemeetnow.auth_service.service.UserLogPersistenceService;
import com.wemeetnow.auth_service.service.UserLogService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MiddleCraftControllerTest {
    private MiddleCraftService middleCraftService;
    private MiddleCraftController controller;

    @BeforeEach
    void setUp() {
        middleCraftService = mock(MiddleCraftService.class);
        controller = new MiddleCraftController(
                middleCraftService,
                new UserLogService(mock(UserLogPersistenceService.class)),
                mock(JwtUtil.class),
                mock(UserRepository.class)
        );
    }

    @Test
    void createsSharedSpaceAndReturnsCraftId() {
        UUID craftId = UUID.randomUUID();
        MiddleCraftDetailResponseDto detail = MiddleCraftDetailResponseDto.builder()
                .craft(MiddleCraftResponseDto.builder().craftId(craftId).build())
                .starts(List.of())
                .build();
        when(middleCraftService.create(org.mockito.ArgumentMatchers.any()))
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
    void rejectsMalformedCraftIdBeforeCallingService() {
        assertThatThrownBy(() -> controller.get("not-a-uuid", new MockHttpServletRequest()))
                .isInstanceOf(com.wemeetnow.auth_service.exception.CustomException.class);
    }
}
