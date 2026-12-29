package com.wemeetnow.auth_service.dto;

import java.time.LocalDateTime;

public record FriendRequestNotificationDto(Long id, Long senderId, String senderName,
                                           String senderNickname, LocalDateTime createdAt,
                                           LocalDateTime readAt) {}
