package com.wemeetnow.chat_service.controller;

import com.wemeetnow.chat_service.dto.AuthUserDto;
import com.wemeetnow.chat_service.exception.ChatRoomParticipantException;
import com.wemeetnow.chat_service.service.ChatNotificationService;
import com.wemeetnow.chat_service.service.ChatPushService;
import com.wemeetnow.chat_service.service.CommonService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class ChatNotificationControllerTest {
    private final CommonService common = mock(CommonService.class);
    private final ChatNotificationService notifications = mock(ChatNotificationService.class);
    private final ChatPushService push = mock(ChatPushService.class);
    private final ChatNotificationController controller = new ChatNotificationController(common, notifications, push);
    private final MockHttpServletRequest request = new MockHttpServletRequest();

    @BeforeEach
    void setup() {
        request.addHeader("Authorization", "Bearer token");
        AuthUserDto user = new AuthUserDto();
        user.setUserId(42L);
        when(common.fetchUserFromAuthService("Bearer token")).thenReturn(user);
    }

    @Test
    void registersSubscriptionForAuthenticatedUser() {
        var body = new ChatNotificationController.SubscriptionRequest("endpoint", "key", "auth");
        assertThat(controller.subscribe(body, request).getStatusCode()).isEqualTo("2000");
        verify(notifications).saveSubscription(42L, "endpoint", "key", "auth");
    }

    @Test
    void rejectsInvalidSubscriptionWithoutSaving() {
        var body = new ChatNotificationController.SubscriptionRequest("bad", "key", "auth");
        doThrow(new IllegalArgumentException("잘못된 구독")).when(push).validateSubscription("bad", "key", "auth");
        assertThatThrownBy(() -> controller.subscribe(body, request))
                .isInstanceOfSatisfying(ChatRoomParticipantException.class,
                        ex -> assertThat(ex.getHttpStatus().value()).isEqualTo(400));
        verifyNoInteractions(notifications);
    }

    @Test
    void doesNotDeleteAnotherUsersNotification() {
        when(notifications.delete(42L, 10L)).thenReturn(false);
        assertThatThrownBy(() -> controller.delete(10L, request))
                .isInstanceOfSatisfying(ChatRoomParticipantException.class,
                        ex -> assertThat(ex.getHttpStatus().value()).isEqualTo(404));
    }
}
