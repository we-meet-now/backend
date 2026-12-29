package com.wemeetnow.auth_service.dto;

import java.time.LocalDateTime;

public record FriendAcceptanceNotificationDto(Long id, Long accepterId, String accepterName,
                                              String accepterNickname, LocalDateTime createdAt,
                                              LocalDateTime readAt) {}
