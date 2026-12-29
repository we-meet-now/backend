package com.wemeetnow.auth_service.service;

import com.wemeetnow.auth_service.domain.enums.FriendStatus;
import com.wemeetnow.auth_service.repository.FriendRepository;
import org.junit.jupiter.api.Test;
import java.time.LocalDateTime;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class FriendRequestResponseTest {
    private final FriendRepository friends = mock(FriendRepository.class);
    private final FriendRequestNotificationService service = new FriendRequestNotificationService(friends);

    @Test
    void acceptsOnlyTheRecipientsPendingRequestAndCreatesAcceptanceInSameUpdate() {
        when(friends.acceptRequestById(eq(10L), eq(2L), eq(FriendStatus.NEW), eq(FriendStatus.WAIT), any(LocalDateTime.class))).thenReturn(1);
        assertThat(service.accept(2L, 10L)).isTrue();
        assertThat(service.accept(3L, 10L)).isFalse();
        verify(friends).acceptRequestById(eq(10L), eq(2L), eq(FriendStatus.NEW), eq(FriendStatus.WAIT), any(LocalDateTime.class));
    }

    @Test
    void rejectOnlyUpdatesTheRecipientsPendingRequest() {
        when(friends.rejectRequestById(10L, 2L, FriendStatus.DEL, FriendStatus.WAIT)).thenReturn(1);
        assertThat(service.reject(2L, 10L)).isTrue();
        assertThat(service.reject(3L, 10L)).isFalse();
        verify(friends, never()).acceptRequestById(anyLong(), anyLong(), any(), any(), any());
    }
}
