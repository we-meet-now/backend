package com.wemeetnow.chat_service.repository;

import com.wemeetnow.chat_service.domain.ChatPushSubscription;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.Optional;

public interface ChatPushSubscriptionRepository extends JpaRepository<ChatPushSubscription, Long> {
    Optional<ChatPushSubscription> findByEndpoint(String endpoint);
    List<ChatPushSubscription> findByUserIdIn(List<Long> userIds);
    @Transactional
    long deleteByEndpointAndUserId(String endpoint, Long userId);
}
