package com.wemeetnow.chat_service.domain;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "home_notification",
        indexes = @Index(name = "idx_home_notification_user_read", columnList = "user_id,read_at"),
        uniqueConstraints = @UniqueConstraint(name = "uq_home_notification_event", columnNames = {"user_id", "event_key"}))
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class HomeNotification {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "user_id", nullable = false)
    private Long userId;
    @Column(name = "room_id", nullable = false)
    private Long roomId;
    @Column(name = "room_name", nullable = false)
    private String roomName;
    @Column(nullable = false, length = 32)
    private String category;
    @Column(nullable = false, length = 1024)
    private String message;
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
    @Column(name = "read_at")
    private LocalDateTime readAt;
    @Column(name = "event_key", length = 128)
    private String eventKey;
}
