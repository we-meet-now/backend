package com.wemeetnow.auth_service.service;

import com.wemeetnow.auth_service.domain.enums.FriendStatus;
import com.wemeetnow.auth_service.dto.FriendRequestNotificationDto;
import com.wemeetnow.auth_service.dto.FriendAcceptanceNotificationDto;
import com.wemeetnow.auth_service.repository.FriendRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

@Service
@RequiredArgsConstructor
public class FriendRequestNotificationService {
    private final FriendRepository friends;

    @Transactional(readOnly = true)
    public List<FriendRequestNotificationDto> list(Long userId) {
        return friends.findRequestNotifications(userId, FriendStatus.WAIT, PageRequest.of(0, 100));
    }

    @Transactional(readOnly = true)
    public long unreadCount(Long userId) {
        return friends.countUnreadRequestNotifications(userId, FriendStatus.WAIT);
    }

    @Transactional
    public boolean markRead(Long userId, Long id) {
        return friends.markRequestNotificationRead(id, userId, FriendStatus.WAIT, LocalDateTime.now()) != 0;
    }

    @Transactional
    public void markAllRead(Long userId) {
        friends.markAllRequestNotificationsRead(userId, FriendStatus.WAIT, LocalDateTime.now());
    }

    @Transactional
    public boolean delete(Long userId, Long id) {
        return friends.deleteRequestNotification(id, userId, FriendStatus.WAIT, LocalDateTime.now()) != 0;
    }

    @Transactional
    public boolean accept(Long userId, Long id) {
        return friends.acceptRequestById(id, userId, FriendStatus.NEW, FriendStatus.WAIT,
                LocalDateTime.now(ZoneId.of("Asia/Seoul"))) != 0;
    }

    @Transactional
    public boolean reject(Long userId, Long id) {
        return friends.rejectRequestById(id, userId, FriendStatus.DEL, FriendStatus.WAIT) != 0;
    }

    @Transactional(readOnly = true)
    public List<FriendAcceptanceNotificationDto> acceptances(Long userId) {
        return friends.findAcceptanceNotifications(userId, PageRequest.of(0, 100));
    }

    @Transactional(readOnly = true)
    public long unreadAcceptanceCount(Long userId) {
        return friends.countUnreadAcceptanceNotifications(userId);
    }

    @Transactional
    public boolean markAcceptanceRead(Long userId, Long id) {
        return friends.markAcceptanceNotificationRead(id, userId, LocalDateTime.now()) != 0;
    }

    @Transactional
    public void markAllAcceptancesRead(Long userId) {
        friends.markAllAcceptanceNotificationsRead(userId, LocalDateTime.now());
    }

    @Transactional
    public boolean deleteAcceptance(Long userId, Long id) {
        return friends.deleteAcceptanceNotification(id, userId, LocalDateTime.now()) != 0;
    }
}
