package com.wemeetnow.auth_service.controller;

import com.wemeetnow.auth_service.config.jwt.JwtUtil;
import com.wemeetnow.auth_service.domain.User;
import com.wemeetnow.auth_service.domain.UserLog;
import com.wemeetnow.auth_service.domain.enums.ErrorCode;
import com.wemeetnow.auth_service.exception.CustomException;
import com.wemeetnow.auth_service.service.GoogleCalendarService;
import com.wemeetnow.auth_service.service.UserLogPersistenceService;
import com.wemeetnow.auth_service.service.UserLogService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class GoogleCalendarControllerTest {
    @Test
    void authenticatesAndLogsSuccessAndFailure() {
        var jwt = mock(JwtUtil.class);
        var service = mock(GoogleCalendarService.class);
        var persistence = mock(UserLogPersistenceService.class);
        var controller = new GoogleCalendarController(jwt, service, new UserLogService(persistence));
        var request = new MockHttpServletRequest("GET", "/api/auth/v1/google-calendar/events");
        var user = User.builder().username("test").build();
        user.setId(42L);
        when(jwt.getAuthenticatedUser(request)).thenReturn(user);
        assertThat(controller.status(request).getStatusCode().value()).isEqualTo(200);
        when(service.events(42L, 2026, 1, "Asia/Seoul"))
                .thenThrow(new CustomException(ErrorCode.GOOGLE_CALENDAR_NOT_CONNECTED));
        assertThatThrownBy(() -> controller.events(2026, 1, "Asia/Seoul", request)).isInstanceOf(CustomException.class);
        ArgumentCaptor<UserLog> logs = ArgumentCaptor.forClass(UserLog.class);
        verify(persistence, times(2)).insert(logs.capture());
        assertThat(logs.getAllValues()).extracting(UserLog::getInpUserId).containsExactly("42", "42");
        assertThat(logs.getAllValues()).extracting(UserLog::getResponseStatus).containsExactly(200, 409);

        when(jwt.getAuthenticatedUser(request)).thenThrow(new CustomException(ErrorCode.UNAUTHORIZED));
        assertThatThrownBy(() -> controller.status(request)).isInstanceOf(CustomException.class);
        verify(service, times(1)).status(42L);
        verify(persistence, times(3)).insert(logs.capture());
        assertThat(logs.getValue().getInpUserId()).isNull();
        assertThat(logs.getValue().getResponseStatus()).isEqualTo(401);
    }
}
