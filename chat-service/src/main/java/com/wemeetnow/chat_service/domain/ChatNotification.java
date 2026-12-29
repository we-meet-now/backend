package com.wemeetnow.chat_service.domain;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "chat_notification", indexes = {
        @Index(name = "idx_chat_notification_user", columnList = "user_id,id"),
        @Index(name = "idx_chat_notification_user_read", columnList = "user_id,read_at")
})
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ChatNotification {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "user_id", nullable = false)
    private Long userId;
    @Column(name = "chat_room_id", nullable = false)
    private Long chatRoomId;
    @Column(name = "room_name", nullable = false)
    private String roomName;
    @Column(name = "sender_name", nullable = false)
    private String senderName;
    @Column(nullable = false, length = 1024)
    private String message;
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
    @Column(name = "read_at")
    private LocalDateTime readAt;
}
