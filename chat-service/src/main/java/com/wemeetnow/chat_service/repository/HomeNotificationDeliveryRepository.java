package com.wemeetnow.chat_service.repository;

import com.wemeetnow.chat_service.domain.HomeNotificationDelivery;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HomeNotificationDeliveryRepository extends JpaRepository<HomeNotificationDelivery, Long> {
    boolean existsByUserIdAndEventKey(Long userId, String eventKey);
}
