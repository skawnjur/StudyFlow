package com.cituccs.studyflow.Service;

import com.cituccs.studyflow.Entity.Reminder;
import com.cituccs.studyflow.Entity.TimeBlock;
import com.cituccs.studyflow.Repository.ReminderRepository;
import com.cituccs.studyflow.Repository.TimeBlockRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Service
public class ReminderService {

    private static final Logger log = LoggerFactory.getLogger(ReminderService.class);

    private final ReminderRepository reminderRepository;
    private final TimeBlockRepository timeBlockRepository;

    public ReminderService(ReminderRepository reminderRepository, TimeBlockRepository timeBlockRepository) {
        this.reminderRepository = reminderRepository;
        this.timeBlockRepository = timeBlockRepository;
    }

    // Get all reminders for a specific time block
    public List<Reminder> getRemindersByBlock(int blockId) {
        return reminderRepository.findByBlockID(blockId);
    }

    // Get all reminders across all time blocks in a schedule using a single join query
    public List<Reminder> getRemindersBySchedule(int scheduleId) {
        return reminderRepository.findByScheduleID(scheduleId);
    }

    // Add a reminder to an existing time block (returns empty Optional if block does not exist)
    public Optional<Reminder> addReminder(int blockId, Reminder reminder) {
        if (!timeBlockRepository.existsById(blockId)) {
            return Optional.empty();
        }
        reminder.setBlockID(blockId);
        reminder.setAnchor(Reminder.normalizeAnchor(reminder.getAnchor()));
        return Optional.of(reminderRepository.save(reminder));
    }

    // Update a reminder's offset or anchor and reset trigger state when the reminder occurrence changes
    public Optional<Reminder> updateReminder(int reminderId, Reminder updated) {
        return reminderRepository.findById(reminderId).map(existing -> {
            String existingAnchor = Reminder.normalizeAnchor(existing.getAnchor());
            String nextAnchor = Reminder.normalizeAnchor(updated.getAnchor());
            boolean changed = existing.getOffsetMinutes() != updated.getOffsetMinutes()
                    || !existingAnchor.equals(nextAnchor);
            if (changed) {
                existing.setOffsetMinutes(updated.getOffsetMinutes());
                existing.setAnchor(nextAnchor);
                existing.setSent(false);
                existing.setLastTriggeredForDate(null);
                existing.setLastTriggeredAt(null);
            }
            return reminderRepository.save(existing);
        });
    }

    // Delete a single reminder (returns true if deleted, false if not found)
    public boolean deleteReminder(int reminderId) {
        if (!reminderRepository.existsById(reminderId)) {
            return false;
        }
        reminderRepository.deleteById(reminderId);
        return true;
    }

    // Helper used by TimeBlockService when deleting a parent time block
    public void deleteRemindersByBlockId(int blockId) {
        reminderRepository.deleteAll(reminderRepository.findByBlockID(blockId));
    }

    // Reset trigger state for a block's reminders whenever the block's day or start/end time changes
    public void resetTriggersForBlock(int blockId) {
        List<Reminder> reminders = reminderRepository.findByBlockID(blockId);
        if (reminders.isEmpty()) {
            return;
        }
        for (Reminder reminder : reminders) {
            reminder.setSent(false);
            reminder.setLastTriggeredForDate(null);
            reminder.setLastTriggeredAt(null);
        }
        reminderRepository.saveAll(reminders);
    }

    // Seed default reminders (5m before start, at start, at end) for newly imported blocks that have none
    public int createDefaultRemindersForBlocks(List<TimeBlock> blocks) {
        if (blocks == null || blocks.isEmpty()) {
            return 0;
        }
        List<Reminder> toSave = new ArrayList<>();
        int seededBlockCount = 0;
        for (TimeBlock block : blocks) {
            if (block == null || block.getBlockID() <= 0) {
                continue;
            }
            if (reminderRepository.findByBlockID(block.getBlockID()).isEmpty()) {
                toSave.addAll(buildDefaultReminders(block.getBlockID()));
                seededBlockCount++;
            }
        }
        if (!toSave.isEmpty()) {
            reminderRepository.saveAll(toSave);
        }
        return seededBlockCount;
    }

    // Automatically backfill existing blocks that have zero reminders once the app is ready
    @EventListener(ApplicationReadyEvent.class)
    public void backfillDefaultRemindersOnStartup() {
        try {
            int seededBlockCount = backfillDefaultRemindersForExistingBlocks();
            if (seededBlockCount > 0) {
                log.info("Backfilled default reminders for {} existing time block(s).", seededBlockCount);
            }
        } catch (Exception ex) {
            log.warn("Skipped startup default reminder backfill: {}", ex.getMessage());
        }
    }

    public int backfillDefaultRemindersForExistingBlocks() {
        List<TimeBlock> allBlocks = timeBlockRepository.findAll();
        if (allBlocks == null || allBlocks.isEmpty()) {
            return 0;
        }
        List<Integer> existingIds = reminderRepository.findDistinctBlockIdsWithReminders();
        Set<Integer> blocksWithReminders = existingIds != null ? new HashSet<>(existingIds) : Set.of();

        List<Reminder> toSave = new ArrayList<>();
        int seededBlockCount = 0;
        for (TimeBlock block : allBlocks) {
            if (block == null || block.getBlockID() <= 0) {
                continue;
            }
            if (!blocksWithReminders.contains(block.getBlockID())) {
                toSave.addAll(buildDefaultReminders(block.getBlockID()));
                seededBlockCount++;
            }
        }
        if (!toSave.isEmpty()) {
            reminderRepository.saveAll(toSave);
        }
        return seededBlockCount;
    }

    private List<Reminder> buildDefaultReminders(int blockId) {
        return List.of(
                createDefaultReminder(blockId, 5, Reminder.ANCHOR_START),
                createDefaultReminder(blockId, 0, Reminder.ANCHOR_START),
                createDefaultReminder(blockId, 0, Reminder.ANCHOR_END)
        );
    }

    private Reminder createDefaultReminder(int blockId, int offsetMinutes, String anchor) {
        Reminder reminder = new Reminder();
        reminder.setBlockID(blockId);
        reminder.setOffsetMinutes(offsetMinutes);
        reminder.setAnchor(anchor);
        reminder.setSent(false);
        return reminder;
    }
}
