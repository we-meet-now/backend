package com.wemeetnow.chat_service.repository;

import com.wemeetnow.chat_service.config.common.CurrentUserAuditorAware;
import com.wemeetnow.chat_service.domain.Chat;
import com.wemeetnow.chat_service.domain.ChatRead;
import com.wemeetnow.chat_service.domain.enums.ChatType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:chat_unread_count;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(CurrentUserAuditorAware.class)
class ChatUnreadCountIntegrationTest {
    @Autowired ChatRepository chats;
    @Autowired ChatReadRepository reads;

    @Test
    void excludesEntryEventsButPreservesOtherUnreadAndRoomUserScoping() {
        Chat message = save(1L, ChatType.CHAT);
        save(1L, ChatType.ENTER);
        save(1L, ChatType.LEAVE);
        save(1L, null);
        save(2L, ChatType.ENTER);
        save(2L, ChatType.CHAT);
        reads.saveAndFlush(new ChatRead(message.getChatId(), 42L));

        assertThat(chats.countNotReadByRoomIdAndUserId(1L, 42L)).isEqualTo(2);
        assertThat(chats.countNotReadByRoomIdAndUserId(1L, 99L)).isEqualTo(3);
        assertThat(chats.countNotReadByRoomIdAndUserId(2L, 42L)).isEqualTo(1);
        assertThat(chats.countNotReadByRoomIdAndUserId(3L, 42L)).isZero();
    }

    private Chat save(Long roomId, ChatType type) {
        return chats.saveAndFlush(Chat.builder()
                .chatRoomId(roomId).userId(13L).message("message").chatType(type).build());
    }
}
