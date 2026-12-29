package com.wemeetnow.chat_service.domain;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "home_notification_preference")
@Getter
@Setter
@NoArgsConstructor
public class HomeNotificationPreference {
    @Id
    @Column(name = "user_id")
    private Long userId;
    @Column(name = "remind_pre_alert", nullable = false)
    private boolean remindPreAlert;
    @Column(name = "remind_d1", nullable = false)
    private boolean remindD1;
    @Column(name = "remind_dday", nullable = false)
    private boolean remindDday;
    @Column(name = "schedule_change", nullable = false)
    private boolean scheduleChange;
    @Column(name = "schedule_delete", nullable = false)
    private boolean scheduleDelete;
    @Column(name = "calendar_create", nullable = false)
    private boolean calendarCreate;
    @Column(name = "calendar_change", nullable = false)
    private boolean calendarChange;
}
