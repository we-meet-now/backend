package com.wemeetnow.chat_service.service;

import com.wemeetnow.chat_service.config.common.CurrentUserAuditorAware;
import com.wemeetnow.chat_service.domain.ChatParticipant;
import com.wemeetnow.chat_service.domain.ChatRoom;
import com.wemeetnow.chat_service.domain.HomeNotificationPreference;
import com.wemeetnow.chat_service.domain.Schedule;
import com.wemeetnow.chat_service.repository.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:home_notifications;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({CurrentUserAuditorAware.class, HomeNotificationService.class,
        ScheduleNotificationService.class, ScheduleReminderScheduler.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class HomeNotificationIntegrationTest {
    @Autowired ChatRoomRepository rooms;
    @Autowired ChatParticipantRepository participants;
    @Autowired ScheduleRepository schedules;
    @Autowired HomeNotificationPreferenceRepository preferences;
    @Autowired HomeNotificationDeliveryRepository deliveries;
    @Autowired HomeNotificationService home;
    @Autowired ScheduleNotificationService notificationService;
    @Autowired ScheduleReminderScheduler scheduler;

    @Test
    void sendsOnlyEnabledConfirmedRemindersToActiveParticipantsOnceEvenAfterDeletion() {
        ChatRoom room = rooms.saveAndFlush(ChatRoom.builder().chatRoomNm("방").build());
        participant(room.getChatRoomId(), 1L, 'Y');
        participant(room.getChatRoomId(), 2L, 'Y');
        participant(room.getChatRoomId(), 3L, 'N');
        preference(1L, true, true, true);
        preference(2L, true, false, false);
        preference(3L, true, true, true);
        LocalDate today = LocalDate.of(2027, 1, 1);
        Schedule tomorrow = schedules.saveAndFlush(Schedule.builder().roomId(room.getChatRoomId())
                .userId(1L).useYn("Y").confirmed(true).scheduledAt(today.plusDays(1).atTime(12, 0)).build());
        schedules.saveAndFlush(Schedule.builder().roomId(room.getChatRoomId())
                .userId(1L).useYn("Y").confirmed(false).scheduledAt(today.atTime(12, 0)).build());

        scheduler.sendFor(today);
        assertThat(home.unreadCount(1L)).isEqualTo(1);
        assertThat(home.unreadCount(2L)).isZero();
        assertThat(home.unreadCount(3L)).isZero();
        long id = home.list(1L).get(0).getId();
        assertThat(home.markRead(2L, id)).isFalse();
        assertThat(home.markRead(1L, id)).isTrue();
        assertThat(home.unreadCount(1L)).isZero();
        assertThat(home.delete(1L, id)).isTrue();
        scheduler.sendFor(today);
        assertThat(home.list(1L)).isEmpty();
        assertThat(deliveries.findAll().stream().filter(d -> d.getUserId().equals(1L))).hasSize(1);

        tomorrow.setScheduledAt(today.atTime(12, 0));
        schedules.saveAndFlush(tomorrow);
        scheduler.sendFor(today);
        assertThat(home.unreadCount(1L)).isEqualTo(1);
        home.markAllRead(1L);
        assertThat(home.unreadCount(1L)).isZero();
    }

    @Test
    void scheduleChangesNotifyOnlyOtherActiveParticipantsWhoOptedIn() {
        ChatRoom room = rooms.saveAndFlush(ChatRoom.builder().chatRoomNm("일정 방").build());
        participant(room.getChatRoomId(), 11L, 'Y');
        participant(room.getChatRoomId(), 12L, 'Y');
        participant(room.getChatRoomId(), 13L, 'Y');
        HomeNotificationPreference allowed = preference(12L, false, false, false);
        allowed.setCalendarCreate(true);
        preferences.saveAndFlush(allowed);
        Schedule schedule = schedules.saveAndFlush(Schedule.builder().roomId(room.getChatRoomId())
                .userId(11L).useYn("Y").build());

        notificationService.scheduleChanged(schedule, 11L, "create");
        assertThat(home.unreadCount(11L)).isZero();
        assertThat(home.unreadCount(12L)).isEqualTo(1);
        assertThat(home.unreadCount(13L)).isZero();
    }

    @Test
    void simultaneousReminderDeliveryCreatesOnlyOneNotification() throws Exception {
        ChatRoom room = rooms.saveAndFlush(ChatRoom.builder().chatRoomNm("동시 발송").build());
        participant(room.getChatRoomId(), 31L, 'Y');
        preference(31L, true, true, true);
        LocalDate date = LocalDate.of(2027, 2, 1);
        Schedule schedule = schedules.saveAndFlush(Schedule.builder().roomId(room.getChatRoomId())
                .userId(31L).useYn("Y").confirmed(true).scheduledAt(date.atTime(12, 0)).build());
        var executor = Executors.newFixedThreadPool(2);
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        try {
            Runnable send = () -> {
                ready.countDown();
                try {
                    if (!start.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Start timed out");
                    notificationService.deliverReminder(31L, schedule.getScheduleId(), date, false);
                } catch (DataIntegrityViolationException ignored) {
                    // A concurrent sender won the unique delivery key.
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(ex);
                }
            };
            var first = executor.submit(send);
            var second = executor.submit(send);
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            first.get(10, TimeUnit.SECONDS);
            second.get(10, TimeUnit.SECONDS);
            assertThat(home.unreadCount(31L)).isEqualTo(1);
            assertThat(deliveries.findAll().stream().filter(d -> d.getUserId().equals(31L))).hasSize(1);
        } finally {
            executor.shutdownNow();
        }
    }

    private void participant(Long room, Long user, char active) {
        participants.saveAndFlush(ChatParticipant.builder().chatRoomId(room).userId(user).useYn(active).build());
    }

    private HomeNotificationPreference preference(Long user, boolean parent, boolean d1, boolean dday) {
        HomeNotificationPreference p = new HomeNotificationPreference();
        p.setUserId(user);
        p.setRemindPreAlert(parent);
        p.setRemindD1(d1);
        p.setRemindDday(dday);
        return preferences.saveAndFlush(p);
    }
}
