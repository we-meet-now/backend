package com.wemeetnow.auth_service.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "google_calendar_connection")
@Getter
@Setter
@NoArgsConstructor
public class GoogleCalendarConnection {
    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "google_email")
    private String email;

    @Column(name = "refresh_token", length = 4096)
    private String refreshToken;

    @Column(name = "oauth_state", length = 128)
    private String state;

    @Column(name = "state_expires_at")
    private Instant stateExpiresAt;

    @Column(name = "write_authorized", nullable = false)
    private boolean writeAuthorized;

    public GoogleCalendarConnection(Long userId) {
        this.userId = userId;
    }
}
