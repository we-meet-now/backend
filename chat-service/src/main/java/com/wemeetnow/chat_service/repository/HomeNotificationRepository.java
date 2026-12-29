package com.wemeetnow.chat_service.repository;

import com.wemeetnow.chat_service.domain.HomeNotification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.LocalDateTime;
import java.util.List;

public interface HomeNotificationRepository extends JpaRepository<HomeNotification, Long> {
    List<HomeNotification> findTop100ByUserIdOrderByIdDesc(Long userId);
    long countByUserIdAndReadAtIsNull(Long userId);
    long deleteByIdAndUserId(Long id, Long userId);
    boolean existsByUserIdAndEventKey(Long userId, String eventKey);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update HomeNotification n set n.readAt = coalesce(n.readAt, :now) where n.id = :id and n.userId = :userId")
    int markRead(@Param("id") Long id, @Param("userId") Long userId, @Param("now") LocalDateTime now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update HomeNotification n set n.readAt = :now where n.userId = :userId and n.readAt is null")
    int markAllRead(@Param("userId") Long userId, @Param("now") LocalDateTime now);
}
