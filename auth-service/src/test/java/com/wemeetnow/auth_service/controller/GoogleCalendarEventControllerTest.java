package com.wemeetnow.auth_service.controller;

import com.wemeetnow.auth_service.config.jwt.JwtUtil;
import com.wemeetnow.auth_service.domain.User;
import com.wemeetnow.auth_service.domain.UserLog;
import com.wemeetnow.auth_service.domain.enums.ErrorCode;
import com.wemeetnow.auth_service.dto.GoogleCalendarDtos.UpdateEventRequest;
import com.wemeetnow.auth_service.exception.CustomException;
import com.wemeetnow.auth_service.service.GoogleCalendarEventService;
import com.wemeetnow.auth_service.service.UserLogPersistenceService;
import com.wemeetnow.auth_service.service.UserLogService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class GoogleCalendarEventControllerTest {
    @Test
    void logsAuthenticatedSuccessAndFailureAndRejectsUnauthenticatedRequest() {
        var jwt = mock(JwtUtil.class);
        var service = mock(GoogleCalendarEventService.class);
        var persistence = mock(UserLogPersistenceService.class);
        var controller = new GoogleCalendarEventController(jwt, service, new UserLogService(persistence));
        var request = new MockHttpServletRequest("PATCH", "/api/auth/v1/google-calendar/events/event1");
        var user = User.builder().username("test").build();
        user.setId(42L);
        var body = new UpdateEventRequest("meeting", "2026-03-01", "2026-03-02", true);
        when(jwt.getAuthenticatedUser(request)).thenReturn(user);

        assertThat(controller.update("event1", body, request).getStatusCode().value()).isEqualTo(200);
        verify(service).update(42L, "event1", body);
        doThrow(new CustomException(ErrorCode.GOOGLE_CALENDAR_EVENT_NOT_FOUND)).when(service).delete(42L, "missing");
        assertThatThrownBy(() -> controller.delete("missing", request)).isInstanceOf(CustomException.class);
        when(jwt.getAuthenticatedUser(request)).thenThrow(new CustomException(ErrorCode.UNAUTHORIZED));
        assertThatThrownBy(() -> controller.delete("event1", request)).isInstanceOf(CustomException.class);
        verify(service, never()).delete(42L, "event1");

        ArgumentCaptor<UserLog> captured = ArgumentCaptor.forClass(UserLog.class);
        verify(persistence, times(3)).insert(captured.capture());
        assertThat(captured.getAllValues()).extracting(UserLog::getInpUserId).containsExactly("42", "42", null);
        assertThat(captured.getAllValues()).extracting(UserLog::getResponseStatus).containsExactly(200, 404, 401);
    }
}
