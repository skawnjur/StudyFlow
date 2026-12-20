package com.cituccs.studyflow.Service;

import com.cituccs.studyflow.DTO.ActiveReminderCandidate;
import com.cituccs.studyflow.DTO.PushDeliverySummary;
import com.cituccs.studyflow.DTO.PushNotificationPayload;
import com.cituccs.studyflow.Entity.PushSubscription;
import com.cituccs.studyflow.Entity.Reminder;
import com.cituccs.studyflow.Entity.TimeBlock;
import com.cituccs.studyflow.Repository.PushSubscriptionRepository;
import com.cituccs.studyflow.Repository.ReminderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class ReminderDispatchScheduler {

    private static final Logger log = LoggerFactory.getLogger(ReminderDispatchScheduler.class);
    private static final Duration GRACE_WINDOW = Duration.ofMinutes(5);
    private static final DateTimeFormatter DISPLAY_TIME_FORMAT = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH);

    private final ReminderRepository reminderRepository;
    private final PushSubscriptionRepository pushSubscriptionRepository;
    private final WebPushService webPushService;
    private final boolean schedulerEnabled;
    private final Clock clock;

    @Autowired
    public ReminderDispatchScheduler(ReminderRepository reminderRepository,
                                     PushSubscriptionRepository pushSubscriptionRepository,
                                     WebPushService webPushService,
                                     @Value("${studyflow.reminders.scheduler-enabled:true}") boolean schedulerEnabled) {
        this(reminderRepository, pushSubscriptionRepository, webPushService, schedulerEnabled, Clock.systemUTC());
    }

    // Constructor with injectable Clock for deterministic unit testing
    public ReminderDispatchScheduler(ReminderRepository reminderRepository,
                                     PushSubscriptionRepository pushSubscriptionRepository,
                                     WebPushService webPushService,
                                     boolean schedulerEnabled,
                                     Clock clock) {
        this.reminderRepository = reminderRepository;
        this.pushSubscriptionRepository = pushSubscriptionRepository;
        this.webPushService = webPushService;
        this.schedulerEnabled = schedulerEnabled;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    @Scheduled(fixedRate = 60_000)
    public void runScheduledDispatch() {
        if (!schedulerEnabled) {
            return;
        }
        dispatchDueReminders();
    }

    public DispatchReport dispatchDueReminders() {
        if (!webPushService.isConfigured()) {
            log.debug("Reminder dispatch skipped because Web Push is not configured.");
            return new DispatchReport(0, 0, 0, 0, false);
        }

        List<ActiveReminderCandidate> candidates = reminderRepository.findActiveScheduleReminders();
        if (candidates == null || candidates.isEmpty()) {
            return new DispatchReport(0, 0, 0, 0, true);
        }

        // Batch-fetch all push subscriptions for affected users in one query (ordered by updatedAt DESC)
        Set<Integer> userIds = new LinkedHashSet<>();
        for (ActiveReminderCandidate candidate : candidates) {
            if (candidate != null) {
                userIds.add(candidate.getUserID());
            }
        }

        Map<Integer, List<PushSubscription>> subscriptionsByUser = new LinkedHashMap<>();
        if (!userIds.isEmpty()) {
            List<PushSubscription> allSubscriptions =
                    pushSubscriptionRepository.findByUserIDInOrderByUpdatedAtDesc(userIds);
            if (allSubscriptions != null) {
                for (PushSubscription subscription : allSubscriptions) {
                    subscriptionsByUser
                            .computeIfAbsent(subscription.getUserID(), ignored -> new ArrayList<>())
                            .add(subscription);
                }
            }
        }

        Instant nowInstant = clock.instant();
        LocalDateTime nowUtc = LocalDateTime.ofInstant(nowInstant, ZoneOffset.UTC);

        int evaluated = 0;
        int dispatched = 0;
        int failed = 0;
        int skipped = 0;

        for (ActiveReminderCandidate candidate : candidates) {
            if (candidate == null || candidate.getReminder() == null || candidate.getTimeBlock() == null) {
                continue;
            }
            evaluated++;

            if (!candidate.isScheduleActive()) {
                skipped++;
                continue;
            }

            Reminder reminder = candidate.getReminder();
            TimeBlock block = candidate.getTimeBlock();
            List<PushSubscription> userSubscriptions = subscriptionsByUser.get(candidate.getUserID());

            if (userSubscriptions == null || userSubscriptions.isEmpty()) {
                skipped++;
                continue;
            }

            // TODO(you) — Step 1: Pick the target LocalTime based on reminder.isEndAnchor().
            // Right now it always uses block.getStartTime().
            // Update this so END-anchored reminders use block.getEndTime() (and skip if null).
            DayOfWeek blockDay = parseDayOfWeek(block.getDayOfWeek());
            LocalTime targetTime = reminder.isEndAnchor() ? block.getEndTime() :
            block.getStartTime();
            if (blockDay == null || targetTime == null || reminder.getOffsetMinutes() < 0) {
                skipped++;
                continue;
            }

            ZoneId userZone = WebPushService.resolveZoneFromSubscriptions(userSubscriptions);
            LocalDate todayInUserZone = nowInstant.atZone(userZone).toLocalDate();

            boolean matchedDueOccurrence = false;
            for (int dayOffset = 0; dayOffset <= 2; dayOffset++) {
                LocalDate occurrenceDate = todayInUserZone.plusDays(dayOffset);
                if (occurrenceDate.getDayOfWeek() != blockDay) {
                    continue;
                }

                ZonedDateTime startsAt = ZonedDateTime.of(occurrenceDate, targetTime, userZone);
                ZonedDateTime triggerAt = startsAt.minusMinutes(reminder.getOffsetMinutes());
                Instant triggerInstant = triggerAt.toInstant();
                Instant windowEnd = triggerInstant.plus(GRACE_WINDOW);

                // Grace window: [triggerAt, triggerAt + 5 minutes)
                if (nowInstant.isBefore(triggerInstant) || !nowInstant.isBefore(windowEnd)) {
                    continue;
                }

                matchedDueOccurrence = true;

                // Fast duplicate check before hitting the database
                if (occurrenceDate.equals(reminder.getLastTriggeredForDate())) {
                    skipped++;
                    break;
                }

                LocalDate previousTriggeredDate = reminder.getLastTriggeredForDate();
                LocalDateTime previousTriggeredAt = reminder.getLastTriggeredAt();

                // Atomically claim this (reminderID, occurrenceDate) to prevent concurrent duplicate sends
                int claimedRows = reminderRepository.claimOccurrence(reminder.getReminderID(), occurrenceDate, nowUtc);
                if (claimedRows == 0) {
                    skipped++;
                    break;
                }

                PushNotificationPayload payload = buildPayload(reminder, block, occurrenceDate, startsAt);
                boolean deliverySucceeded = false;
                try {
                    PushDeliverySummary summary = webPushService.sendToSubscriptions(userSubscriptions, payload);
                    deliverySucceeded = summary != null && summary.hasAnyDelivery();
                } catch (Exception ex) {
                    log.warn("Unexpected error dispatching reminder {}: {}", reminder.getReminderID(), ex.getMessage());
                }

                if (deliverySucceeded) {
                    LocalDateTime sentAt = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
                    reminderRepository.markOccurrenceSent(reminder.getReminderID(), occurrenceDate, sentAt);
                    reminder.setLastTriggeredForDate(occurrenceDate);
                    reminder.setLastTriggeredAt(sentAt);
                    reminder.setSent(true);
                    dispatched++;
                } else {
                    reminderRepository.releaseOccurrenceClaim(
                            reminder.getReminderID(),
                            occurrenceDate,
                            previousTriggeredDate,
                            previousTriggeredAt
                    );
                    failed++;
                }
                break;
            }

            if (!matchedDueOccurrence) {
                skipped++;
            }
        }

        return new DispatchReport(evaluated, dispatched, failed, skipped, true);
    }

    private PushNotificationPayload buildPayload(Reminder reminder,
                                                 TimeBlock block,
                                                 LocalDate occurrenceDate,
                                                 ZonedDateTime startsAt) {
        String courseCode = block.getCourseCode() != null ? block.getCourseCode().trim() : "";
        String blockTitle = block.getTitle() != null ? block.getTitle().trim() : "";

        String title;
        if (!courseCode.isEmpty() && !blockTitle.isEmpty()
                && !blockTitle.toUpperCase(Locale.ENGLISH).startsWith(courseCode.toUpperCase(Locale.ENGLISH))) {
            title = courseCode + " — " + blockTitle;
        } else if (!blockTitle.isEmpty()) {
            title = blockTitle;
        } else if (!courseCode.isEmpty()) {
            title = courseCode;
        } else {
            title = "Upcoming StudyFlow Block";
        }

        // TODO(you) — Step 2: Update leadText & body for END-anchored reminders!
        // Hint: pass reminder.isEndAnchor() into formatOffsetLead(...) so:
        //   - START + 0 min -> "Starting now"
        //   - END   + 0 min -> "Finished" (or "Block finished")
        //   - END   + N min -> "Ends in N minutes"
        String leadText = formatOffsetLead(reminder.getOffsetMinutes(), reminder.isEndAnchor());
        String formattedTime = startsAt.format(DISPLAY_TIME_FORMAT);
        String room = block.getRoomLocation() != null ? block.getRoomLocation().trim() : "";
        String body = room.isEmpty() || "TBA".equalsIgnoreCase(room)
                ? leadText + " at " + formattedTime
                : leadText + " at " + formattedTime + " • " + room;

        PushNotificationPayload payload = new PushNotificationPayload(
                reminder.getReminderID(),
                block.getBlockID(),
                title,
                body,
                "studyflow-reminder-" + reminder.getReminderID() + "-" + occurrenceDate,
                "/",
                startsAt.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME),
                reminder.getOffsetMinutes()
        );
        payload.setAnchor(Reminder.normalizeAnchor(reminder.getAnchor()));
        payload.setBlockType(block.getBlockType());
        return payload;
    }

    private String formatOffsetLead(int offsetMinutes, boolean isEnd) {
        if (offsetMinutes == 0) {
            return isEnd ? "Finished" : "Starting now";
        }
        String prefix = isEnd ? "Ends in " : "Starts in ";
        if (offsetMinutes >= 1440 && offsetMinutes % 1440 == 0) {
            int days = offsetMinutes / 1440;
            return prefix + days + (days == 1 ? " day" : " days");
        }
        if (offsetMinutes >= 60 && offsetMinutes % 60 == 0) {
            int hours = offsetMinutes / 60;
            return prefix + hours + (hours == 1 ? " hour" : " hours");
        }
        return prefix + offsetMinutes + (offsetMinutes == 1 ? " minute" : " minutes");
    }

    static DayOfWeek parseDayOfWeek(String rawDay) {
        if (rawDay == null || rawDay.isBlank()) {
            return null;
        }
        return switch (rawDay.trim().toUpperCase(Locale.ENGLISH)) {
            case "MON", "MONDAY" -> DayOfWeek.MONDAY;
            case "TUE", "TUES", "TUESDAY" -> DayOfWeek.TUESDAY;
            case "WED", "WEDS", "WEDNESDAY" -> DayOfWeek.WEDNESDAY;
            case "THU", "THUR", "THURS", "THURSDAY" -> DayOfWeek.THURSDAY;
            case "FRI", "FRIDAY" -> DayOfWeek.FRIDAY;
            case "SAT", "SATURDAY" -> DayOfWeek.SATURDAY;
            case "SUN", "SUNDAY" -> DayOfWeek.SUNDAY;
            default -> null;
        };
    }

    public record DispatchReport(int evaluated, int dispatched, int failed, int skipped, boolean pushEnabled) {}
}
