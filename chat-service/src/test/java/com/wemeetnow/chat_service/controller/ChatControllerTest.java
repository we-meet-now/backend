package com.wemeetnow.chat_service.controller;

import com.wemeetnow.chat_service.config.ChatUserPrincipal;
import com.wemeetnow.chat_service.domain.enums.ChatType;
import com.wemeetnow.chat_service.dto.ChatDto;
import com.wemeetnow.chat_service.dto.ChatResponseDto;
import com.wemeetnow.chat_service.dto.GuestTokenRefreshDto;
import com.wemeetnow.chat_service.service.ChatService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import java.security.Principal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ChatControllerTest {

    private ChatService chatService;
    private ChatController chatController;
    private SimpMessagingTemplate messagingTemplate;

    @BeforeEach
    void setUp() {
        chatService = mock(ChatService.class);
        messagingTemplate = mock(SimpMessagingTemplate.class);
        chatController = new ChatController(chatService, messagingTemplate);
    }

    @Test
    void sendsLoginMessageUsingAuthenticatedPrincipal() throws Exception {
        ChatDto chatDto = new ChatDto();
        chatDto.setChatRoomId(13L);
        chatDto.setMessage("guest message");
        chatDto.setChatType(ChatType.CHAT);
        ChatResponseDto expected = mock(ChatResponseDto.class);
        when(chatService.saveMessage(13L, 42L, "guest message", ChatType.CHAT, "member-name"))
                .thenReturn(expected);

        ChatResponseDto response = chatController.sendMessage(chatDto, principal(42L, null, false, "member-name"));

        assertThat(response).isSameAs(expected);
        verify(chatService).saveMessage(13L, 42L, "guest message", ChatType.CHAT, "member-name");
    }

    @Test
    void sendsGuestMessageUsingTokenIdentityWithoutClientUuid() throws Exception {
        ChatDto chatDto = new ChatDto();
        chatDto.setChatRoomId(13L);
        chatDto.setMessage("guest message");
        chatDto.setChatType(ChatType.CHAT);
        ChatResponseDto expected = mock(ChatResponseDto.class);
        when(chatService.saveMessage(13L, 42L, "guest message", ChatType.CHAT, "guest-name")).thenReturn(expected);

        ChatResponseDto response = chatController.sendMessage(
                chatDto, principal(42L, "guest-uuid", true, "guest-name"));

        assertThat(response).isSameAs(expected);
        verify(chatService).saveMessage(13L, 42L, "guest message", ChatType.CHAT, "guest-name");
    }

    @Test
    void sendsBrowserGuestMessageWithoutClientSuppliedUuidOrUserId() throws Exception {
        ChatDto chatDto = new ChatDto();
        chatDto.setChatRoomId(13L);
        chatDto.setMessage("browser guest message");
        chatDto.setChatType(ChatType.CHAT);
        ChatResponseDto expected = mock(ChatResponseDto.class);
        when(chatService.saveMessage(13L, 54L, "browser guest message", ChatType.CHAT, "browser-guest"))
                .thenReturn(expected);
        ChatUserPrincipal principal = new ChatUserPrincipal(
                54L, "server-resolved-uuid", true, "browser-guest", null, "N", true);

        ChatResponseDto response = chatController.sendMessage(chatDto, principal);

        assertThat(response).isSameAs(expected);
        verify(chatService).saveMessage(13L, 54L, "browser guest message", ChatType.CHAT, "browser-guest");
    }

    @Test
    void savesOnlyTheFirstRoomEntryEvent() throws Exception {
        ChatDto chatDto = new ChatDto();
        chatDto.setChatRoomId(13L);
        chatDto.setChatType(ChatType.ENTER);
        ChatResponseDto expected = mock(ChatResponseDto.class);
        when(chatService.hasUserEnteredRoom(13L, 42L)).thenReturn(false);
        when(chatService.saveMessage(13L, 42L, "42 님이 입장했습니다.", ChatType.ENTER, "member-name"))
                .thenReturn(expected);

        ChatResponseDto response = chatController.addUser(
                chatDto, principal(42L, null, false, "member-name"));

        assertThat(response).isSameAs(expected);
        verify(chatService).saveMessage(13L, 42L, "42 님이 입장했습니다.", ChatType.ENTER, "member-name");
    }

    @Test
    void doesNotSaveOrBroadcastRepeatedRoomEntry() throws Exception {
        ChatDto chatDto = new ChatDto();
        chatDto.setChatRoomId(13L);
        chatDto.setChatType(ChatType.ENTER);
        when(chatService.hasUserEnteredRoom(13L, 42L)).thenReturn(true);

        ChatResponseDto response = chatController.addUser(
                chatDto, principal(42L, null, false, "member-name"));

        assertThat(response).isNull();
        verify(chatService).hasUserEnteredRoom(13L, 42L);
        org.mockito.Mockito.verify(chatService, org.mockito.Mockito.never())
                .saveMessage(org.mockito.ArgumentMatchers.anyLong(),
                        org.mockito.ArgumentMatchers.anyLong(),
                        org.mockito.ArgumentMatchers.anyString(),
                        org.mockito.ArgumentMatchers.any(),
                        org.mockito.ArgumentMatchers.any());
    }

    @Test
    void storesLeaveEventAsLeaveInsteadOfEntry() throws Exception {
        ChatDto chatDto = new ChatDto();
        chatDto.setChatRoomId(13L);
        chatDto.setChatType(ChatType.LEAVE);
        ChatResponseDto expected = mock(ChatResponseDto.class);
        when(chatService.saveMessage(13L, 42L, "42 님이 퇴장했습니다.", ChatType.LEAVE, "member-name"))
                .thenReturn(expected);

        ChatResponseDto response = chatController.addUser(
                chatDto, principal(42L, null, false, "member-name"));

        assertThat(response).isSameAs(expected);
        verify(chatService).saveMessage(13L, 42L, "42 님이 퇴장했습니다.", ChatType.LEAVE, "member-name");
    }

    @Test
    void sendsRefreshedGuestTokenOnlyToAuthenticatedUserQueue() throws Exception {
        ChatDto chatDto = new ChatDto();
        chatDto.setChatRoomId(13L);
        chatDto.setMessage("message");
        chatDto.setChatType(ChatType.CHAT);
        ChatUserPrincipal principal = new ChatUserPrincipal(
                42L, "guest-uuid", true, null, "new-guest-token", "Y");

        chatController.sendMessage(chatDto, principal);

        ArgumentCaptor<Object> payloadCaptor = ArgumentCaptor.forClass(Object.class);
        verify(messagingTemplate).convertAndSendToUser(
                org.mockito.ArgumentMatchers.eq("42"),
                org.mockito.ArgumentMatchers.eq("/queue/guest-token"),
                payloadCaptor.capture());

        assertThat(payloadCaptor.getValue()).isInstanceOf(GuestTokenRefreshDto.class);
        GuestTokenRefreshDto refreshDto = (GuestTokenRefreshDto) payloadCaptor.getValue();
        assertThat(refreshDto.getGuestToken()).isEqualTo("new-guest-token");
        assertThat(refreshDto.getIsRefreshed()).isEqualTo("Y");
    }

    @Test
    void rejectsMessagesWithoutAnAuthenticatedPrincipal() {
        ChatDto chatDto = new ChatDto();
        chatDto.setChatRoomId(13L);
        chatDto.setMessage("guest message");
        chatDto.setChatType(ChatType.CHAT);

        assertThatThrownBy(() -> chatController.sendMessage(chatDto, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("WebSocket 연결에 인증된 토큰이 없습니다.");
    }

    private Principal principal(Long userId, String uuid, boolean guest, String username) {
        return new ChatUserPrincipal(userId, uuid, guest, username);
    }
}
