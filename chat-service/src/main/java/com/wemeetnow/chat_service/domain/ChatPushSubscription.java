package com.wemeetnow.chat_service.domain;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "chat_push_subscription", indexes = @Index(name = "idx_chat_push_user", columnList = "user_id"))
@Getter
@Setter
@NoArgsConstructor
public class ChatPushSubscription {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "user_id", nullable = false)
    private Long userId;
    @Column(nullable = false, unique = true, length = 2048)
    private String endpoint;
    @Column(nullable = false, length = 256)
    private String p256dh;
    @Column(nullable = false, length = 256)
    private String auth;
}
