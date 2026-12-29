package com.wemeetnow.chat_service.domain;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "home_notification_delivery",
        uniqueConstraints = @UniqueConstraint(name = "uq_home_notification_delivery", columnNames = {"user_id", "event_key"}))
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class HomeNotificationDelivery {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "user_id", nullable = false)
    private Long userId;
    @Column(name = "event_key", nullable = false, length = 128)
    private String eventKey;
}
