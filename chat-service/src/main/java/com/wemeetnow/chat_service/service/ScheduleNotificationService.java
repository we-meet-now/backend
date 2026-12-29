package com.wemeetnow.chat_service.service;

import com.wemeetnow.chat_service.domain.HomeNotification;
import com.wemeetnow.chat_service.domain.HomeNotificationDelivery;
import com.wemeetnow.chat_service.domain.HomeNotificationPreference;
import com.wemeetnow.chat_service.domain.Schedule;
import com.wemeetnow.chat_service.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ScheduleNotificationService {
    private final HomeNotificationRepository notifications;
    private final HomeNotificationDeliveryRepository deliveries;
    private final HomeNotificationPreferenceRepository preferences;
    private final ChatParticipantRepository participants;
    private final ChatRoomRepository rooms;
    private final ScheduleRepository schedules;
    private final ApplicationEventPublisher events;

    @Transactional
    public void scheduleChanged(Schedule schedule, Long actorId, String action) {
        String roomName = rooms.findById(schedule.getRoomId()).map(room -> room.getChatRoomNm()).orElse("채팅방");
        if (roomName == null || roomName.isBlank()) roomName = "채팅방";
        String category = switch (action) {
            case "create" -> "추가";
            case "delete" -> "삭제";
            default -> "수정";
        };
        String message = switch (action) {
            case "create" -> "채팅방 일정이 생성되었어요.";
            case "delete" -> "채팅방 일정이 삭제되었어요.";
            default -> "채팅방 일정이 변경되었어요.";
        };
        for (Long userId : participants.findActiveParticipantsByRoomIdInJoinOrder(schedule.getRoomId()).stream()
                .map(p -> p.getUserId()).filter(id -> id != null && !id.equals(actorId)).distinct().toList()) {
            HomeNotificationPreference p = preferences.findById(userId).orElse(null);
            boolean allowed = p != null && switch (action) {
                case "create" -> p.isCalendarCreate();
                case "delete" -> p.isScheduleDelete();
                default -> p.isScheduleChange() || p.isCalendarChange();
            };
            if (allowed) {
                notifications.save(HomeNotification.builder().userId(userId).roomId(schedule.getRoomId())
                        .roomName(roomName).category(category).message(message).createdAt(LocalDateTime.now()).build());
                events.publishEvent(new HomePushEvent(List.of(userId)));
            }
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void deliverReminder(Long userId, Long scheduleId, java.time.LocalDate expectedDate, boolean dayBefore) {
        Schedule schedule = schedules.findActiveById(scheduleId).orElse(null);
        HomeNotificationPreference preference = preferences.findById(userId).orElse(null);
        if (schedule == null || !schedule.isConfirmed() || schedule.getScheduledAt() == null
                || !schedule.getScheduledAt().toLocalDate().equals(expectedDate)
                || preference == null || !preference.isRemindPreAlert()
                || (dayBefore ? !preference.isRemindD1() : !preference.isRemindDday())
                || !participants.existsByChatRoomIdAndUserId(schedule.getRoomId(), userId)) return;
        Long roomId = schedule.getRoomId();
        String eventKey = (dayBefore ? "D1:" : "DDAY:") + scheduleId + ":" + expectedDate;
        if (deliveries.existsByUserIdAndEventKey(userId, eventKey)) return;
        String roomName = rooms.findById(roomId).map(room -> room.getChatRoomNm()).orElse("채팅방");
        if (roomName == null || roomName.isBlank()) roomName = "채팅방";
        String message = dayBefore ? "내일 확정된 약속이 있어요." : "오늘 확정된 약속이 있어요.";
        deliveries.saveAndFlush(HomeNotificationDelivery.builder().userId(userId).eventKey(eventKey).build());
        notifications.save(HomeNotification.builder().userId(userId).roomId(roomId)
                .roomName(roomName).category("리마인드").message(message).createdAt(LocalDateTime.now())
                .eventKey(eventKey).build());
        events.publishEvent(new HomePushEvent(List.of(userId)));
    }

    public record HomePushEvent(List<Long> recipients) {}
}
