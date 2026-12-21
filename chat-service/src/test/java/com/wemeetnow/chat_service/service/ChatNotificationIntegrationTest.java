package com.wemeetnow.chat_service.service;

import com.wemeetnow.chat_service.config.common.CurrentUserAuditorAware;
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

    private static ChatParticipant participant(Long room, Long user, char active) {
        return ChatParticipant.builder().chatRoomId(room).userId(user).useYn(active).build();
    }
}
