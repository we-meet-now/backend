package com.wemeetnow.chat_service.service;

import com.wemeetnow.chat_service.config.common.CurrentUserAuditorAware;
import com.wemeetnow.chat_service.domain.ChatNotification;
import com.wemeetnow.chat_service.domain.ChatParticipant;
import com.wemeetnow.chat_service.domain.ChatRoom;
import com.wemeetnow.chat_service.repository.ChatNotificationRepository;
import com.wemeetnow.chat_service.repository.ChatParticipantRepository;
import com.wemeetnow.chat_service.repository.ChatRoomRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

import java.util.List;
import java.time.LocalDateTime;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:chat_notifications;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({CurrentUserAuditorAware.class, ChatNotificationService.class})
class ChatNotificationIntegrationTest {
    @Autowired ChatNotificationService service;
    @Autowired ChatRoomRepository rooms;
    @Autowired ChatParticipantRepository participants;
    @Autowired ChatNotificationRepository notifications;

    @Test
    void createsOnlyOtherActiveParticipantsNotificationsAndRestrictsDeletion() {
        ChatRoom room = rooms.saveAndFlush(ChatRoom.builder().chatRoomNm("모임").build());
        participants.saveAllAndFlush(List.of(
                participant(room.getChatRoomId(), 1L, 'Y'),
                participant(room.getChatRoomId(), 2L, 'Y'),
                participant(room.getChatRoomId(), 3L, 'N')
        ));

        service.createForMessage(room.getChatRoomId(), 1L, "보낸 사람", "안녕하세요");

        assertThat(service.list(1L)).isEmpty();
        assertThat(service.list(3L)).isEmpty();
        var recipientNotifications = service.list(2L);
        assertThat(recipientNotifications).hasSize(1);
        var notification = recipientNotifications.get(0);
        assertThat(notification.getMessage()).isEqualTo("안녕하세요");
        assertThat(notification.getRoomName()).isEqualTo("모임");
        assertThat(service.delete(1L, notification.getId())).isFalse();
        assertThat(service.delete(2L, notification.getId())).isTrue();
        assertThat(service.list(2L)).isEmpty();
    }

    @Test
    void rejectsNonParticipantWithoutCreatingNotifications() {
        ChatRoom room = rooms.saveAndFlush(ChatRoom.builder().chatRoomNm("모임").build());
        participants.saveAndFlush(participant(room.getChatRoomId(), 2L, 'Y'));

        assertThatThrownBy(() -> service.createForMessage(room.getChatRoomId(), 1L, "이름", "메시지"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(notifications.count()).isZero();
    }

    @Test
    void readOperationsAreIdempotentAndScopedToTheOwner() {
        ChatNotification first = notifications.saveAndFlush(notification(1L));
        ChatNotification second = notifications.saveAndFlush(notification(1L));
        ChatNotification other = notifications.saveAndFlush(notification(2L));
        assertThat(service.unreadCount(1L)).isEqualTo(2);
        assertThat(service.markRead(2L, first.getId())).isFalse();
        assertThat(service.unreadCount(1L)).isEqualTo(2);

        assertThat(service.markRead(1L, first.getId())).isTrue();
        LocalDateTime readAt = notifications.findById(first.getId()).orElseThrow().getReadAt();
        assertThat(readAt).isNotNull();
        assertThat(service.markRead(1L, first.getId())).isTrue();
        assertThat(notifications.findById(first.getId()).orElseThrow().getReadAt()).isEqualTo(readAt);
        assertThat(service.unreadCount(1L)).isEqualTo(1);

        service.markAllRead(1L);
        assertThat(service.unreadCount(1L)).isZero();
        assertThat(notifications.findById(second.getId()).orElseThrow().getReadAt()).isNotNull();
        assertThat(notifications.findById(other.getId()).orElseThrow().getReadAt()).isNull();
        assertThat(service.unreadCount(2L)).isEqualTo(1);
        assertThat(service.markRead(1L, Long.MAX_VALUE)).isFalse();
    }

    @Test
    void unreadCountAndMarkAllIncludeNotificationsBeyondListLimit() {
        notifications.saveAllAndFlush(IntStream.range(0, 105).mapToObj(i -> notification(1L)).toList());
        assertThat(service.list(1L)).hasSize(100);
        assertThat(service.unreadCount(1L)).isEqualTo(105);
        service.markAllRead(1L);
        assertThat(service.unreadCount(1L)).isZero();
    }

    private static ChatNotification notification(Long userId) {
        return ChatNotification.builder().userId(userId).chatRoomId(1L).roomName("방")
                .senderName("보낸 사람").message("메시지").createdAt(LocalDateTime.now()).build();
    }

    private static ChatParticipant participant(Long room, Long user, char active) {
        return ChatParticipant.builder().chatRoomId(room).userId(user).useYn(active).build();
    }
}
