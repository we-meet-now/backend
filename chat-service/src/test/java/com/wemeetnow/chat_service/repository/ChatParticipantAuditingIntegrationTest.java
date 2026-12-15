package com.wemeetnow.chat_service.repository;

import com.wemeetnow.chat_service.config.common.CurrentUserAuditorAware;
import com.wemeetnow.chat_service.domain.ChatParticipant;
import com.wemeetnow.chat_service.domain.ChatRoom;
import com.wemeetnow.chat_service.domain.Chat;
import com.wemeetnow.chat_service.domain.enums.ChatType;
import com.wemeetnow.chat_service.repository.ChatRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:chat_participant_audit;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(CurrentUserAuditorAware.class)
class ChatParticipantAuditingIntegrationTest {

    @Autowired
    private ChatParticipantRepository chatParticipantRepository;

    @Autowired
    private ChatRoomRepository chatRoomRepository;

    @Autowired
    private ChatRepository chatRepository;

    @PersistenceContext
    private EntityManager entityManager;

    @BeforeEach
    void authenticateInitialUser() {
        authenticateAs(13L);
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void storesCreatorAndModifierIdsWhenParticipantIsInserted() {
        ChatParticipant participant = chatParticipantRepository.saveAndFlush(ChatParticipant.builder()
                .chatRoomId(5L)
                .userId(13L)
                .useYn('Y')
                .build());

        assertThat(participant.getInpUserId()).isEqualTo("13");
        assertThat(participant.getMdfyUserId()).isEqualTo("13");
    }

    @Test
    void storesCreatorAndModifierIdsForChatRoomInsertAndTracksSubsequentUpdates() {
        ChatRoom room = chatRoomRepository.saveAndFlush(ChatRoom.builder()
                .chatRoomNm("initial room")
                .build());

        assertThat(room.getInpUserId()).isEqualTo("13");
        assertThat(room.getMdfyUserId()).isEqualTo("13");

        authenticateAs(42L);
        room.setChatRoomNm("updated room");
        ChatRoom updatedRoom = chatRoomRepository.saveAndFlush(room);

        assertThat(updatedRoom.getInpUserId()).isEqualTo("13");
        assertThat(updatedRoom.getMdfyUserId()).isEqualTo("42");
        assertThat(updatedRoom.getMdfyDate()).isNotNull();
    }

    @Test
    void countsActiveRoomParticipantsIncludingTheCurrentUser() {
        ChatRoom room = chatRoomRepository.saveAndFlush(ChatRoom.builder()
                .chatRoomNm("group room")
                .build());
        chatParticipantRepository.saveAllAndFlush(List.of(
                ChatParticipant.builder().chatRoomId(room.getChatRoomId()).userId(13L).useYn('Y').build(),
                ChatParticipant.builder().chatRoomId(room.getChatRoomId()).userId(42L).useYn('Y').build(),
                ChatParticipant.builder().chatRoomId(room.getChatRoomId()).userId(84L).useYn('Y').build(),
                ChatParticipant.builder().chatRoomId(room.getChatRoomId()).userId(96L).useYn('N').build()
        ));

        assertThat(chatParticipantRepository.countByChatRoomIdAndUseYn(room.getChatRoomId(), 'Y'))
                .isEqualTo(3);
        assertThat(chatParticipantRepository.findActiveParticipantsByRoomIdInJoinOrder(room.getChatRoomId()))
                .extracting(ChatParticipant::getUserId)
                .containsExactly(13L, 42L, 84L);
        assertThat(chatParticipantRepository.findByChatRoomId(room.getChatRoomId(), 13L))
                .containsExactly(13L, 42L, 84L);
        assertThat(chatParticipantRepository.findByChatRoomId(room.getChatRoomId(), 999L)).isEmpty();
        assertThat(chatRoomRepository.findByUserId(13L))
                .extracting(ChatRoom::getChatRoomId)
                .containsExactly(room.getChatRoomId());
    }

    @Test
    void tracksFirstEntryPerUserAndRoomOnly() {
        chatRepository.saveAndFlush(Chat.builder()
                .chatRoomId(5L)
                .userId(13L)
                .message("entered")
                .chatType(ChatType.ENTER)
                .build());

        assertThat(chatRepository.existsByChatRoomIdAndUserIdAndChatType(5L, 13L, ChatType.ENTER)).isTrue();
        assertThat(chatRepository.existsByChatRoomIdAndUserIdAndChatType(5L, 42L, ChatType.ENTER)).isFalse();
        assertThat(chatRepository.existsByChatRoomIdAndUserIdAndChatType(8L, 13L, ChatType.ENTER)).isFalse();
    }

    @Test
    void storesAuthenticatedModifierIdOnParticipantDeactivation() {
        ChatParticipant participant = chatParticipantRepository.saveAndFlush(ChatParticipant.builder()
                .chatRoomId(5L)
                .userId(13L)
                .useYn('Y')
                .build());

        authenticateAs(42L);
        chatParticipantRepository.removeByChatRoomIdAndUserIds(5L, List.of(13L), "42");
        entityManager.clear();

        ChatParticipant updated = chatParticipantRepository.findById(participant.getChatParticipantId())
                .orElseThrow();
        assertThat(updated.getUseYn()).isEqualTo('N');
        assertThat(updated.getMdfyUserId()).isEqualTo("42");
        assertThat(updated.getMdfyDate()).isNotNull();
    }

    private void authenticateAs(Long userId) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        userId, null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
    }
}
