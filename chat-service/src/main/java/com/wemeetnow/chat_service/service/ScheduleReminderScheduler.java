package com.wemeetnow.chat_service.service;

import com.wemeetnow.chat_service.domain.Schedule;
import com.wemeetnow.chat_service.repository.ChatParticipantRepository;
import com.wemeetnow.chat_service.repository.ScheduleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.time.LocalDate;
import java.time.ZoneId;

@Component
@RequiredArgsConstructor
@Slf4j
public class ScheduleReminderScheduler {
    private final ScheduleRepository schedules;
    private final ChatParticipantRepository participants;
    private final ScheduleNotificationService notifications;

    @Scheduled(cron = "0 * 10 * * *", zone = "Asia/Seoul")
    public void sendReminders() {
        sendFor(LocalDate.now(ZoneId.of("Asia/Seoul")));
    }

    void sendFor(LocalDate today) {
        sendForDate(today, false);
        sendForDate(today.plusDays(1), true);
    }

    private void sendForDate(LocalDate date, boolean dayBefore) {
        for (Schedule schedule : schedules.findConfirmedBetween(date.atStartOfDay(), date.plusDays(1).atStartOfDay())) {
            participants.findActiveParticipantsByRoomIdInJoinOrder(schedule.getRoomId()).stream()
                    .map(p -> p.getUserId()).filter(id -> id != null).distinct().forEach(userId -> {
                        try {
                            notifications.deliverReminder(userId, schedule.getScheduleId(), date, dayBefore);
                        } catch (DataIntegrityViolationException ex) {
                            log.warn("일정 리마인드 중복 또는 저장 제약 오류: scheduleId={}, userId={}",
                                    schedule.getScheduleId(), userId);
                        } catch (RuntimeException ex) {
                            log.error("일정 리마인드 전송 실패: scheduleId={}, userId={}",
                                    schedule.getScheduleId(), userId, ex);
                        }
                    });
        }
    }
}
