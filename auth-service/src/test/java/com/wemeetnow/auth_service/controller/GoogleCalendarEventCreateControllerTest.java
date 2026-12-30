package com.wemeetnow.auth_service.controller;

import com.wemeetnow.auth_service.config.jwt.JwtUtil;
import com.wemeetnow.auth_service.domain.User;
import com.wemeetnow.auth_service.domain.UserLog;
import com.wemeetnow.auth_service.dto.GoogleCalendarDtos.CreateEventRequest;
import com.wemeetnow.auth_service.dto.GoogleCalendarDtos.Event;
import com.wemeetnow.auth_service.service.GoogleCalendarEventService;
import com.wemeetnow.auth_service.service.UserLogPersistenceService;
import com.wemeetnow.auth_service.service.UserLogService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GoogleCalendarEventCreateControllerTest {
    @Test
    void authenticatesCreatesAndAuditsEvent() {
        var jwt = mock(JwtUtil.class);
        var events = mock(GoogleCalendarEventService.class);
        var persistence = mock(UserLogPersistenceService.class);
        var controller = new GoogleCalendarEventController(jwt, events, new UserLogService(persistence));
        var request = new MockHttpServletRequest("POST", "/api/auth/v1/google-calendar/events");
        var user = User.builder().username("test").build();
        user.setId(42L);
        var body = new CreateEventRequest("meeting", "2026-03-01", "2026-03-02", true);
        var created = new Event("created", "내 캘린더", "meeting",
                "2026-03-01", "2026-03-02", true, true);
        when(jwt.getAuthenticatedUser(request)).thenReturn(user);
        when(events.create(42L, body)).thenReturn(created);

        var response = controller.create(body, request);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody().getData()).isEqualTo(created);
        ArgumentCaptor<UserLog> log = ArgumentCaptor.forClass(UserLog.class);
        verify(persistence).insert(log.capture());
        assertThat(log.getValue().getInpUserId()).isEqualTo("42");
        assertThat(log.getValue().getMenuLink()).isEqualTo("/api/auth/v1/google-calendar/events");
        assertThat(log.getValue().getResponseStatus()).isEqualTo(200);
    }
}
