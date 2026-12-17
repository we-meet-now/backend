package com.wemeetnow.auth_service.controller;

import com.wemeetnow.auth_service.config.jwt.JwtUtil;
import com.wemeetnow.auth_service.domain.User;
import com.wemeetnow.auth_service.domain.UserLog;
import com.wemeetnow.auth_service.domain.enums.ErrorCode;
import com.wemeetnow.auth_service.dto.UserPlaceRequest;
import com.wemeetnow.auth_service.exception.CustomException;
import com.wemeetnow.auth_service.service.UserLogPersistenceService;
import com.wemeetnow.auth_service.service.UserLogService;
import com.wemeetnow.auth_service.service.UserPlaceService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class UserPlaceControllerTest {
    @Test
    void logsAuthenticatedUserAndSuccessOrFailureStatus() {
        JwtUtil jwt = mock(JwtUtil.class);
        UserPlaceService service = mock(UserPlaceService.class);
        UserLogPersistenceService persistence = mock(UserLogPersistenceService.class);
        UserPlaceController controller = new UserPlaceController(jwt, service, new UserLogService(persistence));
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/v1/user-places");
        User user = User.builder().username("test").build();
        user.setId(42L);
        when(jwt.getAuthenticatedUser(request)).thenReturn(user);
        UserPlaceRequest input = new UserPlaceRequest("HOME", null, "집", "주소", 37.0, 127.0);

        assertThat(controller.create(input, request).getStatusCode().value()).isEqualTo(201);
        doThrow(new CustomException(ErrorCode.USER_PLACE_NOT_FOUND)).when(service).delete(42L, 3L);
        assertThatThrownBy(() -> controller.delete(3L, request)).isInstanceOf(CustomException.class);
        ArgumentCaptor<UserLog> logs = ArgumentCaptor.forClass(UserLog.class);
        verify(persistence, times(2)).insert(logs.capture());
        assertThat(logs.getAllValues()).extracting(UserLog::getInpUserId).containsExactly("42", "42");
        assertThat(logs.getAllValues()).extracting(UserLog::getResponseStatus).containsExactly(201, 404);
    }

    @Test
    void authenticationFailureDoesNotCallServiceOrLogAnUnresolvedId() {
        JwtUtil jwt = mock(JwtUtil.class);
        UserPlaceService service = mock(UserPlaceService.class);
        UserLogPersistenceService persistence = mock(UserLogPersistenceService.class);
        UserPlaceController controller = new UserPlaceController(jwt, service, new UserLogService(persistence));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/auth/v1/user-places");
        when(jwt.getAuthenticatedUser(request)).thenThrow(new CustomException(ErrorCode.UNAUTHORIZED));
        assertThatThrownBy(() -> controller.list(request)).isInstanceOf(CustomException.class);
        verifyNoInteractions(service);
        ArgumentCaptor<UserLog> log = ArgumentCaptor.forClass(UserLog.class);
        verify(persistence).insert(log.capture());
        assertThat(log.getValue().getInpUserId()).isNull();
        assertThat(log.getValue().getResponseStatus()).isEqualTo(401);
    }
}
