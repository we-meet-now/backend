package com.wemeetnow.chat_service.repository;

import com.wemeetnow.chat_service.domain.HomeNotificationPreference;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HomeNotificationPreferenceRepository extends JpaRepository<HomeNotificationPreference, Long> {
}
