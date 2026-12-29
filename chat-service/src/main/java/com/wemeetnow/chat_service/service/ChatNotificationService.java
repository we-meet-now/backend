package com.wemeetnow.chat_service.service;

import com.wemeetnow.chat_service.domain.ChatNotification;
import com.wemeetnow.chat_service.domain.ChatPushSubscription;
import com.wemeetnow.chat_service.repository.ChatNotificationRepository;
import com.wemeetnow.chat_service.repository.ChatParticipantRepository;
import com.wemeetnow.chat_service.repository.ChatPushSubscriptionRepository;
import com.wemeetnow.chat_service.repository.ChatRoomRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ChatNotificationService {
    private final ChatParticipantRepository participants;
    private final ChatRoomRepository rooms;
    private final ChatNotificationRepository notifications;
    private final ChatPushSubscriptionRepository subscriptions;
    private final ApplicationEventPublisher events;

    @Transactional
    public void createForMessage(Long roomId, Long senderId, String senderName, String message) {
        List<Long> users = participants.findByChatRoomId(roomId, senderId);
        if (!users.contains(senderId)) {
            throw new IllegalArgumentException("채팅방 참여자만 메시지를 보낼 수 있습니다.");
        }
        String roomName = rooms.findById(roomId)
                .orElseThrow(() -> new IllegalArgumentException("채팅방이 존재하지 않습니다."))
                .getChatRoomNm();
        List<Long> recipients = users.stream().filter(id -> !id.equals(senderId)).distinct().toList();
        LocalDateTime now = LocalDateTime.now();
        notifications.saveAll(recipients.stream().map(id -> ChatNotification.builder()
                .userId(id)
                .chatRoomId(roomId)
                .roomName(roomName == null ? "채팅방" : roomName)
                .senderName(senderName == null || senderName.isBlank() ? "참여자" : senderName)
                .message(message)
                .createdAt(now)
                .build()).toList());
        if (!recipients.isEmpty()) events.publishEvent(new ChatPushEvent(recipients));
    }

    @Transactional(readOnly = true)
    public List<ChatNotification> list(Long userId) {
        return notifications.findTop100ByUserIdOrderByIdDesc(userId);
    }

    @Transactional(readOnly = true)
    public long unreadCount(Long userId) {
        return notifications.countByUserIdAndReadAtIsNull(userId);
    }

    @Transactional
    public boolean markRead(Long userId, Long id) {
        return notifications.markRead(id, userId, LocalDateTime.now()) != 0;
    }

    @Transactional
    public void markAllRead(Long userId) {
        notifications.markAllRead(userId, LocalDateTime.now());
    }

    @Transactional
    public boolean delete(Long userId, Long id) {
        return notifications.deleteByIdAndUserId(id, userId) != 0;
    }

    @Transactional
    public void saveSubscription(Long userId, String endpoint, String p256dh, String auth) {
        ChatPushSubscription subscription = subscriptions.findByEndpoint(endpoint)
                .orElseGet(ChatPushSubscription::new);
        subscription.setUserId(userId);
        subscription.setEndpoint(endpoint);
        subscription.setP256dh(p256dh);
        subscription.setAuth(auth);
        subscriptions.save(subscription);
    }

    @Transactional
    public void deleteSubscription(Long userId, String endpoint) {
        subscriptions.deleteByEndpointAndUserId(endpoint, userId);
    }

    public record ChatPushEvent(List<Long> recipients) {}
}
