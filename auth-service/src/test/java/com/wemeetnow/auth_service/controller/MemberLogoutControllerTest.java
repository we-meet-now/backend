package com.wemeetnow.auth_service.controller;

import com.wemeetnow.auth_service.config.jwt.JwtUtil;
import com.wemeetnow.auth_service.domain.User;
import com.wemeetnow.auth_service.domain.UserLog;
import com.wemeetnow.auth_service.domain.enums.ErrorCode;
import com.wemeetnow.auth_service.dto.MemberLogoutRequest;
import com.wemeetnow.auth_service.exception.CustomException;
import com.wemeetnow.auth_service.service.MemberTokenRevocationService;
import com.wemeetnow.auth_service.service.UserLogPersistenceService;
import com.wemeetnow.auth_service.service.UserLogService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class MemberLogoutControllerTest {
    @Test
    void logsSuccessAndValidationFailureWithPersistedUserId() {
        JwtUtil jwt = mock(JwtUtil.class);
        MemberTokenRevocationService service = mock(MemberTokenRevocationService.class);
        UserLogPersistenceService persistence = mock(UserLogPersistenceService.class);
        MemberLogoutController controller = new MemberLogoutController(jwt, service, new UserLogService(persistence));
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/v1/users/logout");
        User user = User.builder().username("test").build();
        user.setId(42L);
        when(jwt.getAuthenticatedUser(request)).thenReturn(user);
        when(jwt.getMemberAccessToken(request)).thenReturn("access");

        assertThat(controller.logout(new MemberLogoutRequest("refresh"), request).getStatusCode().value()).isEqualTo(200);
        verify(service).revoke(user, "access", "refresh");
        assertThatThrownBy(() -> controller.logout(new MemberLogoutRequest(""), request)).isInstanceOf(CustomException.class);
        ArgumentCaptor<UserLog> logs = ArgumentCaptor.forClass(UserLog.class);
        verify(persistence, times(2)).insert(logs.capture());
        assertThat(logs.getAllValues()).extracting(UserLog::getInpUserId).containsExactly("42", "42");
        assertThat(logs.getAllValues()).extracting(UserLog::getResponseStatus).containsExactly(200, 400);
    }

    @Test
    void rejectsUnauthenticatedRequestWithoutRevoking() {
        JwtUtil jwt = mock(JwtUtil.class);
        MemberTokenRevocationService service = mock(MemberTokenRevocationService.class);
        UserLogPersistenceService persistence = mock(UserLogPersistenceService.class);
        MemberLogoutController controller = new MemberLogoutController(jwt, service, new UserLogService(persistence));
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/v1/users/logout");
        when(jwt.getAuthenticatedUser(request)).thenThrow(new CustomException(ErrorCode.UNAUTHORIZED));

        assertThatThrownBy(() -> controller.logout(new MemberLogoutRequest("refresh"), request)).isInstanceOf(CustomException.class);
        verifyNoInteractions(service);
        ArgumentCaptor<UserLog> log = ArgumentCaptor.forClass(UserLog.class);
        verify(persistence).insert(log.capture());
        assertThat(log.getValue().getInpUserId()).isNull();
        assertThat(log.getValue().getResponseStatus()).isEqualTo(401);
    }
}
