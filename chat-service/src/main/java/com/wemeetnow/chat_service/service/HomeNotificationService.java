package com.wemeetnow.chat_service.service;

import com.wemeetnow.chat_service.domain.HomeNotification;
import com.wemeetnow.chat_service.domain.HomeNotificationPreference;
import com.wemeetnow.chat_service.dto.HomeNotificationPreferenceDto;
import com.wemeetnow.chat_service.repository.HomeNotificationPreferenceRepository;
import com.wemeetnow.chat_service.repository.HomeNotificationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class HomeNotificationService {
    private final HomeNotificationRepository notifications;
    private final HomeNotificationPreferenceRepository preferences;

    @Transactional(readOnly = true)
    public List<HomeNotification> list(Long userId) {
        return notifications.findTop100ByUserIdOrderByIdDesc(userId);
    }

    @Transactional(readOnly = true)
    public long unreadCount(Long userId) {
        return notifications.countByUserIdAndReadAtIsNull(userId);
    }

    @Transactional
    public boolean markRead(Long userId, Long id) {
        return notifications.markRead(id, userId, LocalDateTime.now()) != 0;
    }

    @Transactional
    public void markAllRead(Long userId) {
        notifications.markAllRead(userId, LocalDateTime.now());
    }

    @Transactional
    public boolean delete(Long userId, Long id) {
        return notifications.deleteByIdAndUserId(id, userId) != 0;
    }

    @Transactional(readOnly = true)
    public HomeNotificationPreferenceDto preferences(Long userId) {
        return toDto(preferences.findById(userId).orElseGet(HomeNotificationPreference::new));
    }

    @Transactional
    public HomeNotificationPreferenceDto updatePreferences(Long userId, HomeNotificationPreferenceDto dto) {
        HomeNotificationPreference preference = preferences.findById(userId).orElseGet(HomeNotificationPreference::new);
        preference.setUserId(userId);
        preference.setRemindPreAlert(dto.remindPreAlert());
        preference.setRemindD1(dto.remindD1());
        preference.setRemindDday(dto.remindDday());
        preference.setScheduleChange(dto.scheduleChange());
        preference.setScheduleDelete(dto.scheduleDelete());
        preference.setCalendarCreate(dto.calendarCreate());
        preference.setCalendarChange(dto.calendarChange());
        return toDto(preferences.save(preference));
    }

    private HomeNotificationPreferenceDto toDto(HomeNotificationPreference p) {
        return new HomeNotificationPreferenceDto(p.isRemindPreAlert(), p.isRemindD1(), p.isRemindDday(),
                p.isScheduleChange(), p.isScheduleDelete(), p.isCalendarCreate(), p.isCalendarChange());
    }
}
