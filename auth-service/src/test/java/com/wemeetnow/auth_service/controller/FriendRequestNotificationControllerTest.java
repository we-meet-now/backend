package com.wemeetnow.auth_service.controller;

import com.wemeetnow.auth_service.config.jwt.JwtUtil;
import com.wemeetnow.auth_service.controller.friend.FriendRequestNotificationController;
import com.wemeetnow.auth_service.domain.User;
import com.wemeetnow.auth_service.domain.UserLog;
import com.wemeetnow.auth_service.exception.CustomException;
import com.wemeetnow.auth_service.service.FriendRequestNotificationService;
import com.wemeetnow.auth_service.service.UserLogPersistenceService;
import com.wemeetnow.auth_service.service.UserLogService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class FriendRequestNotificationControllerTest {
    private final JwtUtil jwt = mock(JwtUtil.class);
    private final FriendRequestNotificationService service = mock(FriendRequestNotificationService.class);
    private final UserLogPersistenceService logs = mock(UserLogPersistenceService.class);
    private final FriendRequestNotificationController controller =
            new FriendRequestNotificationController(jwt, service, new UserLogService(logs));
    private final MockHttpServletRequest request = new MockHttpServletRequest("PUT", "/api/auth/v1/friend-request-notifications/10/read");

    @Test
    void marksOnlyAuthenticatedUsersNotificationAndAuditsSuccess() {
        User user = mock(User.class);
        when(user.getId()).thenReturn(7L);
        when(jwt.getAuthenticatedUser(request)).thenReturn(user);
        when(service.markRead(7L, 10L)).thenReturn(true);

        assertThat(controller.markRead(10L, request).getStatusCode().value()).isEqualTo(200);
        verify(service).markRead(7L, 10L);
        ArgumentCaptor<UserLog> log = ArgumentCaptor.forClass(UserLog.class);
        verify(logs).insert(log.capture());
        assertThat(log.getValue().getInpUserId()).isEqualTo("7");
        assertThat(log.getValue().getResponseStatus()).isEqualTo(200);
    }

    @Test
    void refusesOtherUsersNotificationAndAuditsFailure() {
        User user = mock(User.class);
        when(user.getId()).thenReturn(8L);
        when(jwt.getAuthenticatedUser(request)).thenReturn(user);
        assertThatThrownBy(() -> controller.markRead(10L, request)).isInstanceOf(CustomException.class);
        verify(service).markRead(8L, 10L);
        ArgumentCaptor<UserLog> log = ArgumentCaptor.forClass(UserLog.class);
        verify(logs).insert(log.capture());
        assertThat(log.getValue().getInpUserId()).isEqualTo("8");
        assertThat(log.getValue().getResponseStatus()).isEqualTo(404);
    }

    @Test
    void acceptsOnlyAsAuthenticatedRecipient() {
        User user = mock(User.class);
        when(user.getId()).thenReturn(7L);
        when(jwt.getAuthenticatedUser(request)).thenReturn(user);
        when(service.accept(7L, 10L)).thenReturn(true);
        assertThat(controller.accept(10L, request).getStatusCode().value()).isEqualTo(200);
        verify(service).accept(7L, 10L);
    }

    @Test
    void rejectsMissingOrOtherUsersRequest() {
        User user = mock(User.class);
        when(user.getId()).thenReturn(8L);
        when(jwt.getAuthenticatedUser(request)).thenReturn(user);
        assertThatThrownBy(() -> controller.reject(10L, request)).isInstanceOf(CustomException.class);
        verify(service).reject(8L, 10L);
    }
}
