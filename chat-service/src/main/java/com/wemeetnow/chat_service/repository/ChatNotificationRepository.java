package com.wemeetnow.chat_service.repository;

import com.wemeetnow.chat_service.domain.ChatNotification;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ChatNotificationRepository extends JpaRepository<ChatNotification, Long> {
    List<ChatNotification> findTop100ByUserIdOrderByIdDesc(Long userId);
    long deleteByIdAndUserId(Long id, Long userId);
}
