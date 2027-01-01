package com.cituccs.studyflow.Service;

import com.cituccs.studyflow.DTO.ActiveReminderCandidate;
import com.cituccs.studyflow.DTO.PushDeliverySummary;
import com.cituccs.studyflow.DTO.PushNotificationPayload;
import com.cituccs.studyflow.Entity.PushSubscription;
import com.cituccs.studyflow.Entity.Reminder;
import com.cituccs.studyflow.Entity.TimeBlock;
import com.cituccs.studyflow.Repository.PushSubscriptionRepository;
import com.cituccs.studyflow.Repository.ReminderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ReminderDispatchSchedulerTest {

    @Mock
    private ReminderRepository reminderRepository;

    @Mock
    private PushSubscriptionRepository pushSubscriptionRepository;

    @Mock
    private WebPushService webPushService;

    private static final ZoneId MANILA = ZoneId.of("Asia/Manila");

    @BeforeEach
    void setUp() {
        lenient().when(webPushService.isConfigured()).thenReturn(true);
    }

    @Test
    void dispatchesInAsiaManilaTimezone() {
        // Monday 2026-06-15 09:00 Asia/Manila, 15 min before -> triggerAt = 08:45 Asia/Manila (00:45 UTC)
        Instant now = ZonedDateTime.of(2026, 6, 15, 8, 46, 0, 0, MANILA).toInstant();
        Reminder reminder = createReminder(10, 100, 15, false, null, null);
        TimeBlock block = createBlock(100, 1, "MON", LocalTime.of(9, 0), "CSIT321", "App Dev", "NGE 201");
        PushSubscription sub = createSubscription(1, 7, "https://push.example.com/sub/1", "Asia/Manila");

        when(reminderRepository.findActiveScheduleReminders())
                .thenReturn(List.of(new ActiveReminderCandidate(reminder, block, 7, true)));
        when(pushSubscriptionRepository.findByUserIDInOrderByUpdatedAtDesc(Set.of(7)))
                .thenReturn(List.of(sub));
        when(reminderRepository.claimOccurrence(eq(10), eq(LocalDate.of(2026, 6, 15)), any(LocalDateTime.class)))
                .thenReturn(1);
        when(webPushService.sendToSubscriptions(eq(List.of(sub)), any(PushNotificationPayload.class)))
                .thenReturn(new PushDeliverySummary(1, 1, 0, 0, true));

        ReminderDispatchScheduler scheduler = new ReminderDispatchScheduler(
                reminderRepository, pushSubscriptionRepository, webPushService, true, Clock.fixed(now, ZoneId.of("UTC"))
        );

        ReminderDispatchScheduler.DispatchReport report = scheduler.dispatchDueReminders();

        assertEquals(1, report.dispatched());
        assertEquals(0, report.failed());

        ArgumentCaptor<PushNotificationPayload> payloadCaptor = ArgumentCaptor.forClass(PushNotificationPayload.class);
        verify(webPushService).sendToSubscriptions(eq(List.of(sub)), payloadCaptor.capture());
        PushNotificationPayload payload = payloadCaptor.getValue();
        assertEquals(7, payload.getUserId());
        assertEquals(10, payload.getReminderId());
        assertEquals(100, payload.getBlockId());
        assertEquals("CSIT321 — App Dev", payload.getTitle());
        assertEquals(15, payload.getOffsetMinutes());
        assertTrue(payload.getStartsAt().startsWith("2026-06-15T09:00:00+08:00"));
        assertEquals("studyflow-reminder-10-2026-06-15", payload.getTag());

        verify(reminderRepository).markOccurrenceSent(eq(10), eq(LocalDate.of(2026, 6, 15)), any(LocalDateTime.class));
        assertTrue(reminder.isSent());
        assertEquals(LocalDate.of(2026, 6, 15), reminder.getLastTriggeredForDate());
        assertNotNull(reminder.getLastTriggeredAt());
    }

    @Test
    void dispatchesCrossMidnight1440MinuteOffset() {
        // Class on TUE 2026-06-16 08:00 Asia/Manila; 1440 min (1 day) before -> triggerAt = MON 2026-06-15 08:00 Asia/Manila
        Instant now = ZonedDateTime.of(2026, 6, 15, 8, 2, 0, 0, MANILA).toInstant();
        Reminder reminder = createReminder(20, 200, 1440, false, null, null);
        TimeBlock block = createBlock(200, 1, "TUE", LocalTime.of(8, 0), "CSIT340", "Networking", "GLE 302");
        PushSubscription sub = createSubscription(2, 7, "https://push.example.com/sub/2", "Asia/Manila");

        when(reminderRepository.findActiveScheduleReminders())
                .thenReturn(List.of(new ActiveReminderCandidate(reminder, block, 7, true)));
        when(pushSubscriptionRepository.findByUserIDInOrderByUpdatedAtDesc(Set.of(7)))
                .thenReturn(List.of(sub));
        when(reminderRepository.claimOccurrence(eq(20), eq(LocalDate.of(2026, 6, 16)), any(LocalDateTime.class)))
                .thenReturn(1);
        when(webPushService.sendToSubscriptions(eq(List.of(sub)), any(PushNotificationPayload.class)))
                .thenReturn(new PushDeliverySummary(1, 1, 0, 0, true));

        ReminderDispatchScheduler scheduler = new ReminderDispatchScheduler(
                reminderRepository, pushSubscriptionRepository, webPushService, true, Clock.fixed(now, ZoneId.of("UTC"))
        );

        ReminderDispatchScheduler.DispatchReport report = scheduler.dispatchDueReminders();

        assertEquals(1, report.dispatched());
        verify(reminderRepository).claimOccurrence(eq(20), eq(LocalDate.of(2026, 6, 16)), any(LocalDateTime.class));
        verify(reminderRepository).markOccurrenceSent(eq(20), eq(LocalDate.of(2026, 6, 16)), any(LocalDateTime.class));
    }

    @Test
    void enforcesFiveMinuteGraceWindowBoundaries() {
        // Class MON 2026-06-15 09:00 Asia/Manila, 15 min offset -> triggerAt = 08:45:00 Asia/Manila
        // Window is [08:45:00, 08:50:00)
        TimeBlock block = createBlock(300, 1, "MON", LocalTime.of(9, 0), "MATH101", "Calculus", "Room 101");
        PushSubscription sub = createSubscription(3, 9, "https://push.example.com/sub/3", "Asia/Manila");

        when(pushSubscriptionRepository.findByUserIDInOrderByUpdatedAtDesc(Set.of(9)))
                .thenReturn(List.of(sub));
        when(reminderRepository.claimOccurrence(anyInt(), any(LocalDate.class), any(LocalDateTime.class)))
                .thenReturn(1);
        when(webPushService.sendToSubscriptions(eq(List.of(sub)), any(PushNotificationPayload.class)))
                .thenReturn(new PushDeliverySummary(1, 1, 0, 0, true));

        // 1) 1 second before triggerAt (08:44:59) -> skipped
        Reminder rBefore = createReminder(31, 300, 15, false, null, null);
        when(reminderRepository.findActiveScheduleReminders())
                .thenReturn(List.of(new ActiveReminderCandidate(rBefore, block, 9, true)));
        Instant beforeStart = ZonedDateTime.of(2026, 6, 15, 8, 44, 59, 0, MANILA).toInstant();
        ReminderDispatchScheduler.DispatchReport beforeReport = new ReminderDispatchScheduler(
                reminderRepository, pushSubscriptionRepository, webPushService, true, Clock.fixed(beforeStart, ZoneId.of("UTC"))
        ).dispatchDueReminders();
        assertEquals(0, beforeReport.dispatched());

        // 2) Exact triggerAt (08:45:00) -> dispatched (inclusive lower bound)
        Reminder rStart = createReminder(32, 300, 15, false, null, null);
        when(reminderRepository.findActiveScheduleReminders())
                .thenReturn(List.of(new ActiveReminderCandidate(rStart, block, 9, true)));
        Instant exactStart = ZonedDateTime.of(2026, 6, 15, 8, 45, 0, 0, MANILA).toInstant();
        ReminderDispatchScheduler.DispatchReport startReport = new ReminderDispatchScheduler(
                reminderRepository, pushSubscriptionRepository, webPushService, true, Clock.fixed(exactStart, ZoneId.of("UTC"))
        ).dispatchDueReminders();
        assertEquals(1, startReport.dispatched());

        // 3) 4m59s after triggerAt (08:49:59) -> dispatched
        Reminder rInside = createReminder(33, 300, 15, false, null, null);
        when(reminderRepository.findActiveScheduleReminders())
                .thenReturn(List.of(new ActiveReminderCandidate(rInside, block, 9, true)));
        Instant insideEnd = ZonedDateTime.of(2026, 6, 15, 8, 49, 59, 0, MANILA).toInstant();
        ReminderDispatchScheduler.DispatchReport insideReport = new ReminderDispatchScheduler(
                reminderRepository, pushSubscriptionRepository, webPushService, true, Clock.fixed(insideEnd, ZoneId.of("UTC"))
        ).dispatchDueReminders();
        assertEquals(1, insideReport.dispatched());

        // 4) Exact triggerAt + 5m (08:50:00) -> skipped (exclusive upper bound)
        Reminder rEnd = createReminder(34, 300, 15, false, null, null);
        when(reminderRepository.findActiveScheduleReminders())
                .thenReturn(List.of(new ActiveReminderCandidate(rEnd, block, 9, true)));
        Instant exactEnd = ZonedDateTime.of(2026, 6, 15, 8, 50, 0, 0, MANILA).toInstant();
        ReminderDispatchScheduler.DispatchReport endReport = new ReminderDispatchScheduler(
                reminderRepository, pushSubscriptionRepository, webPushService, true, Clock.fixed(exactEnd, ZoneId.of("UTC"))
        ).dispatchDueReminders();
        assertEquals(0, endReport.dispatched());
    }

    @Test
    void preventsSameDayDuplicateDispatch() {
        Instant now = ZonedDateTime.of(2026, 6, 15, 8, 47, 0, 0, MANILA).toInstant();
        // Already triggered for 2026-06-15
        Reminder reminder = createReminder(40, 400, 15, true, LocalDate.of(2026, 6, 15), LocalDateTime.of(2026, 6, 15, 0, 45));
        TimeBlock block = createBlock(400, 1, "MON", LocalTime.of(9, 0), "CS101", "Intro", "NGE 101");
        PushSubscription sub = createSubscription(4, 7, "https://push.example.com/sub/4", "Asia/Manila");

        when(reminderRepository.findActiveScheduleReminders())
                .thenReturn(List.of(new ActiveReminderCandidate(reminder, block, 7, true)));
        when(pushSubscriptionRepository.findByUserIDInOrderByUpdatedAtDesc(Set.of(7)))
                .thenReturn(List.of(sub));

        ReminderDispatchScheduler scheduler = new ReminderDispatchScheduler(
                reminderRepository, pushSubscriptionRepository, webPushService, true, Clock.fixed(now, ZoneId.of("UTC"))
        );

        ReminderDispatchScheduler.DispatchReport report = scheduler.dispatchDueReminders();

        assertEquals(0, report.dispatched());
        assertEquals(1, report.skipped());
        verify(reminderRepository, never()).claimOccurrence(anyInt(), any(), any());
        verify(webPushService, never()).sendToSubscriptions(anyList(), any());
    }

    @Test
    void triggersNextWeekOccurrenceEvenWhenPreviouslySent() {
        // Last triggered on Monday 2026-06-15; now it is Monday 2026-06-22 08:46 Asia/Manila
        Instant nextWeek = ZonedDateTime.of(2026, 6, 22, 8, 46, 0, 0, MANILA).toInstant();
        Reminder reminder = createReminder(50, 500, 15, true, LocalDate.of(2026, 6, 15), LocalDateTime.of(2026, 6, 15, 0, 45));
        TimeBlock block = createBlock(500, 1, "MON", LocalTime.of(9, 0), "CSIT321", "App Dev", "NGE 201");
        PushSubscription sub = createSubscription(5, 7, "https://push.example.com/sub/5", "Asia/Manila");

        when(reminderRepository.findActiveScheduleReminders())
                .thenReturn(List.of(new ActiveReminderCandidate(reminder, block, 7, true)));
        when(pushSubscriptionRepository.findByUserIDInOrderByUpdatedAtDesc(Set.of(7)))
                .thenReturn(List.of(sub));
        when(reminderRepository.claimOccurrence(eq(50), eq(LocalDate.of(2026, 6, 22)), any(LocalDateTime.class)))
                .thenReturn(1);
        when(webPushService.sendToSubscriptions(eq(List.of(sub)), any(PushNotificationPayload.class)))
                .thenReturn(new PushDeliverySummary(1, 1, 0, 0, true));

        ReminderDispatchScheduler scheduler = new ReminderDispatchScheduler(
                reminderRepository, pushSubscriptionRepository, webPushService, true, Clock.fixed(nextWeek, ZoneId.of("UTC"))
        );

        ReminderDispatchScheduler.DispatchReport report = scheduler.dispatchDueReminders();

        assertEquals(1, report.dispatched());
        verify(reminderRepository).claimOccurrence(eq(50), eq(LocalDate.of(2026, 6, 22)), any(LocalDateTime.class));
        verify(reminderRepository).markOccurrenceSent(eq(50), eq(LocalDate.of(2026, 6, 22)), any(LocalDateTime.class));
        assertEquals(LocalDate.of(2026, 6, 22), reminder.getLastTriggeredForDate());
    }

    @Test
    void skipsInactiveSchedules() {
        Instant now = ZonedDateTime.of(2026, 6, 15, 8, 46, 0, 0, MANILA).toInstant();
        Reminder reminder = createReminder(60, 600, 15, false, null, null);
        TimeBlock block = createBlock(600, 2, "MON", LocalTime.of(9, 0), "CSIT321", "Archived", "NGE 201");
        PushSubscription sub = createSubscription(6, 7, "https://push.example.com/sub/6", "Asia/Manila");

        when(reminderRepository.findActiveScheduleReminders())
                .thenReturn(List.of(new ActiveReminderCandidate(reminder, block, 7, false)));
        when(pushSubscriptionRepository.findByUserIDInOrderByUpdatedAtDesc(Set.of(7)))
                .thenReturn(List.of(sub));

        ReminderDispatchScheduler scheduler = new ReminderDispatchScheduler(
                reminderRepository, pushSubscriptionRepository, webPushService, true, Clock.fixed(now, ZoneId.of("UTC"))
        );

        ReminderDispatchScheduler.DispatchReport report = scheduler.dispatchDueReminders();

        assertEquals(0, report.dispatched());
        assertEquals(1, report.skipped());
        verify(reminderRepository, never()).claimOccurrence(anyInt(), any(), any());
        verify(webPushService, never()).sendToSubscriptions(anyList(), any());
    }

    @Test
    void failedDeliveryDoesNotMarkReminderAsSentAndReleasesClaim() {
        Instant now = ZonedDateTime.of(2026, 6, 15, 8, 46, 0, 0, MANILA).toInstant();
        Reminder reminder = createReminder(70, 700, 15, false, null, null);
        TimeBlock block = createBlock(700, 1, "MON", LocalTime.of(9, 0), "CSIT321", "App Dev", "NGE 201");
        PushSubscription sub = createSubscription(7, 7, "https://push.example.com/sub/7", "Asia/Manila");

        when(reminderRepository.findActiveScheduleReminders())
                .thenReturn(List.of(new ActiveReminderCandidate(reminder, block, 7, true)));
        when(pushSubscriptionRepository.findByUserIDInOrderByUpdatedAtDesc(Set.of(7)))
                .thenReturn(List.of(sub));
        when(reminderRepository.claimOccurrence(eq(70), eq(LocalDate.of(2026, 6, 15)), any(LocalDateTime.class)))
                .thenReturn(1);
        when(webPushService.sendToSubscriptions(eq(List.of(sub)), any(PushNotificationPayload.class)))
                .thenReturn(new PushDeliverySummary(1, 0, 1, 0, true));

        ReminderDispatchScheduler scheduler = new ReminderDispatchScheduler(
                reminderRepository, pushSubscriptionRepository, webPushService, true, Clock.fixed(now, ZoneId.of("UTC"))
        );

        ReminderDispatchScheduler.DispatchReport report = scheduler.dispatchDueReminders();

        assertEquals(0, report.dispatched());
        assertEquals(1, report.failed());
        verify(reminderRepository, never()).markOccurrenceSent(anyInt(), any(), any());
        verify(reminderRepository).releaseOccurrenceClaim(70, LocalDate.of(2026, 6, 15), null, null);
        assertFalse(reminder.isSent());
        assertNull(reminder.getLastTriggeredForDate());
        assertNull(reminder.getLastTriggeredAt());
    }

    @Test
    void concurrentDispatchDoesNotDuplicateSameOccurrence() throws Exception {
        Instant now = ZonedDateTime.of(2026, 6, 15, 8, 46, 0, 0, MANILA).toInstant();
        TimeBlock block = createBlock(800, 1, "MON", LocalTime.of(9, 0), "CSIT321", "App Dev", "NGE 201");
        PushSubscription sub = createSubscription(8, 7, "https://push.example.com/sub/8", "Asia/Manila");

        // Each concurrent call fetches a fresh Reminder snapshot (both initially unclaimed)
        when(reminderRepository.findActiveScheduleReminders()).thenAnswer(inv ->
                List.of(new ActiveReminderCandidate(
                        createReminder(80, 800, 15, false, null, null), block, 7, true)));
        when(pushSubscriptionRepository.findByUserIDInOrderByUpdatedAtDesc(Set.of(7)))
                .thenReturn(List.of(sub));

        // Simulate MySQL atomic conditional UPDATE: only the first caller claims the row
        AtomicBoolean claimed = new AtomicBoolean(false);
        when(reminderRepository.claimOccurrence(eq(80), eq(LocalDate.of(2026, 6, 15)), any(LocalDateTime.class)))
                .thenAnswer(inv -> claimed.compareAndSet(false, true) ? 1 : 0);
        when(webPushService.sendToSubscriptions(eq(List.of(sub)), any(PushNotificationPayload.class)))
                .thenReturn(new PushDeliverySummary(1, 1, 0, 0, true));

        ReminderDispatchScheduler scheduler = new ReminderDispatchScheduler(
                reminderRepository, pushSubscriptionRepository, webPushService, true, Clock.fixed(now, ZoneId.of("UTC"))
        );

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<ReminderDispatchScheduler.DispatchReport> task = () -> {
                ready.countDown();
                start.await();
                return scheduler.dispatchDueReminders();
            };
            Future<ReminderDispatchScheduler.DispatchReport> f1 = pool.submit(task);
            Future<ReminderDispatchScheduler.DispatchReport> f2 = pool.submit(task);

            ready.await();
            start.countDown();

            ReminderDispatchScheduler.DispatchReport r1 = f1.get();
            ReminderDispatchScheduler.DispatchReport r2 = f2.get();

            assertEquals(1, r1.dispatched() + r2.dispatched());
            verify(webPushService, times(1)).sendToSubscriptions(eq(List.of(sub)), any(PushNotificationPayload.class));
            verify(reminderRepository, times(1))
                    .markOccurrenceSent(eq(80), eq(LocalDate.of(2026, 6, 15)), any(LocalDateTime.class));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void fallsBackToUtcWhenSubscriptionTimezoneIsInvalid() {
        // Monday 2026-06-15 09:00 UTC, 15 min before -> 08:45 UTC
        Instant now = ZonedDateTime.of(2026, 6, 15, 8, 46, 0, 0, ZoneId.of("UTC")).toInstant();
        Reminder reminder = createReminder(90, 900, 15, false, null, null);
        TimeBlock block = createBlock(900, 1, "MON", LocalTime.of(9, 0), "CS101", "Algorithms", "TBA");
        PushSubscription sub = createSubscription(9, 11, "https://push.example.com/sub/9", "Invalid/Zone");

        when(reminderRepository.findActiveScheduleReminders())
                .thenReturn(List.of(new ActiveReminderCandidate(reminder, block, 11, true)));
        when(pushSubscriptionRepository.findByUserIDInOrderByUpdatedAtDesc(Set.of(11)))
                .thenReturn(List.of(sub));
        when(reminderRepository.claimOccurrence(eq(90), eq(LocalDate.of(2026, 6, 15)), any(LocalDateTime.class)))
                .thenReturn(1);
        when(webPushService.sendToSubscriptions(eq(List.of(sub)), any(PushNotificationPayload.class)))
                .thenReturn(new PushDeliverySummary(1, 1, 0, 0, true));

        ReminderDispatchScheduler scheduler = new ReminderDispatchScheduler(
                reminderRepository, pushSubscriptionRepository, webPushService, true, Clock.fixed(now, ZoneId.of("UTC"))
        );

        ReminderDispatchScheduler.DispatchReport report = scheduler.dispatchDueReminders();
        assertEquals(1, report.dispatched());
    }

    @Test
    void scheduledTickRespectsSchedulerEnabledFlag() {
        Instant now = ZonedDateTime.of(2026, 6, 15, 8, 46, 0, 0, MANILA).toInstant();
        ReminderDispatchScheduler disabledScheduler = new ReminderDispatchScheduler(
                reminderRepository, pushSubscriptionRepository, webPushService, false, Clock.fixed(now, ZoneId.of("UTC"))
        );

        disabledScheduler.runScheduledDispatch();
        verify(reminderRepository, never()).findActiveScheduleReminders();
    }

    @Test
    void dispatchesEndAnchorAtBlockEndWithFinishedCopy() {
        // MON 2026-06-15 09:00-10:00 -> 0m END triggers at MON 10:00 Asia/Manila
        Instant now = ZonedDateTime.of(2026, 6, 15, 10, 1, 0, 0, MANILA).toInstant();
        Reminder reminder = createReminder(91, 901, 0, false, null, null);
        reminder.setAnchor("END");
        TimeBlock block = createBlock(901, 1, "MON", LocalTime.of(9, 0), "CS101", "Algorithms", "NGE 201");
        block.setBlockType("STUDY");
        PushSubscription sub = createSubscription(9, 11, "https://push.example.com/sub/91", "Asia/Manila");

        when(reminderRepository.findActiveScheduleReminders())
                .thenReturn(List.of(new ActiveReminderCandidate(reminder, block, 11, true)));
        when(pushSubscriptionRepository.findByUserIDInOrderByUpdatedAtDesc(Set.of(11)))
                .thenReturn(List.of(sub));
        when(reminderRepository.claimOccurrence(eq(91), eq(LocalDate.of(2026, 6, 15)), any(LocalDateTime.class)))
                .thenReturn(1);
        when(webPushService.sendToSubscriptions(eq(List.of(sub)), any(PushNotificationPayload.class)))
                .thenReturn(new PushDeliverySummary(1, 1, 0, 0, true));

        ReminderDispatchScheduler scheduler = new ReminderDispatchScheduler(
                reminderRepository, pushSubscriptionRepository, webPushService, true, Clock.fixed(now, ZoneId.of("UTC"))
        );

        ReminderDispatchScheduler.DispatchReport report = scheduler.dispatchDueReminders();
        assertEquals(1, report.dispatched());

        ArgumentCaptor<PushNotificationPayload> cap = ArgumentCaptor.forClass(PushNotificationPayload.class);
        verify(webPushService).sendToSubscriptions(eq(List.of(sub)), cap.capture());
        assertEquals("END", cap.getValue().getAnchor());
        assertEquals("STUDY", cap.getValue().getBlockType());
        assertEquals("Finished at 10:00 AM • NGE 201", cap.getValue().getBody());
    }

    @Test
    void overnightBlockEndReminderDispatchesOnNextDayNotStartDay() {
        // MON 23:00 -> 01:00 ends on TUE 2026-06-16 01:00 Asia/Manila
        TimeBlock overnight = createBlock(902, 1, "MON", LocalTime.of(23, 0), "", "Late Study", "");
        overnight.setEndTime(LocalTime.of(1, 0));
        overnight.setBlockType("STUDY");
        PushSubscription sub = createSubscription(9, 11, "https://push.example.com/sub/92", "Asia/Manila");

        // Must NOT fire on MON 01:01 AM (22h before start)
        Instant mon1am = ZonedDateTime.of(2026, 6, 15, 1, 1, 0, 0, MANILA).toInstant();
        Reminder rEarly = createReminder(92, 902, 0, false, null, null);
        rEarly.setAnchor("END");
        when(reminderRepository.findActiveScheduleReminders())
                .thenReturn(List.of(new ActiveReminderCandidate(rEarly, overnight, 11, true)));
        when(pushSubscriptionRepository.findByUserIDInOrderByUpdatedAtDesc(Set.of(11)))
                .thenReturn(List.of(sub));

        ReminderDispatchScheduler earlyScheduler = new ReminderDispatchScheduler(
                reminderRepository, pushSubscriptionRepository, webPushService, true, Clock.fixed(mon1am, ZoneId.of("UTC"))
        );
        assertEquals(0, earlyScheduler.dispatchDueReminders().dispatched());
        verify(reminderRepository, never()).claimOccurrence(eq(92), any(LocalDate.class), any(LocalDateTime.class));

        // MUST fire on TUE 01:01 AM
        Instant tue1am = ZonedDateTime.of(2026, 6, 16, 1, 1, 0, 0, MANILA).toInstant();
        Reminder rDue = createReminder(93, 902, 0, false, null, null);
        rDue.setAnchor("END");
        when(reminderRepository.findActiveScheduleReminders())
                .thenReturn(List.of(new ActiveReminderCandidate(rDue, overnight, 11, true)));
        when(reminderRepository.claimOccurrence(eq(93), eq(LocalDate.of(2026, 6, 15)), any(LocalDateTime.class)))
                .thenReturn(1);
        when(webPushService.sendToSubscriptions(eq(List.of(sub)), any(PushNotificationPayload.class)))
                .thenReturn(new PushDeliverySummary(1, 1, 0, 0, true));

        ReminderDispatchScheduler dueScheduler = new ReminderDispatchScheduler(
                reminderRepository, pushSubscriptionRepository, webPushService, true, Clock.fixed(tue1am, ZoneId.of("UTC"))
        );
        assertEquals(1, dueScheduler.dispatchDueReminders().dispatched());
    }

    private Reminder createReminder(int id, int blockId, int offsetMinutes, boolean sent,
                                    LocalDate lastDate, LocalDateTime lastAt) {
        Reminder r = new Reminder();
        r.setReminderID(id);
        r.setBlockID(blockId);
        r.setOffsetMinutes(offsetMinutes);
        r.setSent(sent);
        r.setLastTriggeredForDate(lastDate);
        r.setLastTriggeredAt(lastAt);
        return r;
    }

    private TimeBlock createBlock(int blockId, int scheduleId, String dayOfWeek, LocalTime startTime,
                                  String courseCode, String title, String room) {
        TimeBlock b = new TimeBlock();
        b.setBlockID(blockId);
        b.setScheduleID(scheduleId);
        b.setDayOfWeek(dayOfWeek);
        b.setStartTime(startTime);
        b.setEndTime(startTime.plusHours(1));
        b.setCourseCode(courseCode);
        b.setTitle(title);
        b.setRoomLocation(room);
        return b;
    }

    private PushSubscription createSubscription(int id, int userId, String endpoint, String timezone) {
        PushSubscription sub = new PushSubscription();
        sub.setSubscriptionID(id);
        sub.setUserID(userId);
        sub.setEndpoint(endpoint);
        sub.setP256dh("dummy-p256dh");
        sub.setAuth("dummy-auth");
        sub.setTimezone(timezone);
        sub.setCreatedAt(LocalDateTime.of(2026, 6, 1, 10, 0));
        sub.setUpdatedAt(LocalDateTime.of(2026, 6, 14, 10, 0));
        return sub;
    }
}
