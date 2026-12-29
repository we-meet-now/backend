package com.wemeetnow.chat_service.controller;

import com.wemeetnow.chat_service.dto.AuthUserDto;
import com.wemeetnow.chat_service.dto.HomeNotificationPreferenceDto;
import com.wemeetnow.chat_service.exception.ChatRoomParticipantException;
import com.wemeetnow.chat_service.service.CommonService;
import com.wemeetnow.chat_service.service.HomeNotificationService;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class HomeNotificationControllerTest {
    private final CommonService common = mock(CommonService.class);
    private final HomeNotificationService service = mock(HomeNotificationService.class);
    private final HomeNotificationController controller = new HomeNotificationController(common, service);

    @Test
    void usesAuthenticatedUserForCountAndRejectsOtherUsersNotification() {
        AuthUserDto user = new AuthUserDto();
        user.setUserId(42L);
        when(common.fetchUserFromAuthService("Bearer token")).thenReturn(user);
        when(service.unreadCount(42L)).thenReturn(2L);
        assertThat(controller.count("Bearer token").getBody().getData().count()).isEqualTo(2);
        assertThatThrownBy(() -> controller.markRead(100L, "Bearer token"))
                .isInstanceOfSatisfying(ChatRoomParticipantException.class,
                        ex -> assertThat(ex.getHttpStatus().value()).isEqualTo(404));
    }

    @Test
    void rejectsIncompletePreferenceWithoutSaving() {
        var dto = new HomeNotificationPreferenceDto(null, true, true, true, true, true, true);
        assertThatThrownBy(() -> controller.preferences("Bearer token", dto))
                .isInstanceOfSatisfying(ChatRoomParticipantException.class,
                        ex -> assertThat(ex.getHttpStatus().value()).isEqualTo(400));
        verifyNoInteractions(service);
    }
}
