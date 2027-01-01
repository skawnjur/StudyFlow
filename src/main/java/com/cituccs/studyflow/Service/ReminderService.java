package com.cituccs.studyflow.Service;

import com.cituccs.studyflow.Entity.Reminder;
import com.cituccs.studyflow.Entity.TimeBlock;
import com.cituccs.studyflow.Repository.ReminderRepository;
import com.cituccs.studyflow.Repository.TimeBlockRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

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

    // Add a reminder to an existing time block (returns existing row instead of duplicating identical timing)
    public Optional<Reminder> addReminder(int blockId, Reminder reminder) {
        if (reminder == null || reminder.getOffsetMinutes() < 0) {
            throw new IllegalArgumentException("offsetMinutes must be 0 or greater.");
        }
        if (!timeBlockRepository.existsById(blockId)) {
            return Optional.empty();
        }
        String normalizedAnchor = Reminder.normalizeAnchor(reminder.getAnchor());
        Optional<Reminder> existingMatch = findMatchingReminder(blockId, reminder.getOffsetMinutes(), normalizedAnchor);
        if (existingMatch.isPresent()) {
            return existingMatch;
        }
        Reminder fresh = new Reminder();
        fresh.setBlockID(blockId);
        fresh.setOffsetMinutes(reminder.getOffsetMinutes());
        fresh.setAnchor(normalizedAnchor);
        fresh.setSent(false);
        fresh.setLastTriggeredForDate(null);
        fresh.setLastTriggeredAt(null);
        try {
            return Optional.of(reminderRepository.save(fresh));
        } catch (DataIntegrityViolationException ex) {
            return findMatchingReminder(blockId, reminder.getOffsetMinutes(), normalizedAnchor)
                    .or(() -> {
                        throw ex;
                    });
        }
    }

    private Optional<Reminder> findMatchingReminder(int blockId, int offsetMinutes, String normalizedAnchor) {
        List<Reminder> existing = reminderRepository.findByBlockID(blockId);
        if (existing != null) {
            for (Reminder current : existing) {
                if (current != null
                        && current.getOffsetMinutes() == offsetMinutes
                        && Reminder.normalizeAnchor(current.getAnchor()).equals(normalizedAnchor)) {
                    return Optional.of(current);
                }
            }
        }
        return Optional.empty();
    }

    // Update a reminder's offset or anchor and reset trigger state when the reminder occurrence changes
    public Optional<Reminder> updateReminder(int reminderId, Reminder updated) {
        if (updated == null || updated.getOffsetMinutes() < 0) {
            throw new IllegalArgumentException("offsetMinutes must be 0 or greater.");
        }
        return reminderRepository.findById(reminderId).map(existing -> {
            String existingAnchor = Reminder.normalizeAnchor(existing.getAnchor());
            String nextAnchor = updated.hasExplicitAnchor()
                    ? Reminder.normalizeAnchor(updated.getAnchor())
                    : existingAnchor;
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

    // Seed default reminders (5m before start, at start, at end) for new blocks, or fill missing start/end alarms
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
            List<Reminder> existing = reminderRepository.findByBlockID(block.getBlockID());
            if (existing == null || existing.isEmpty()) {
                toSave.addAll(buildDefaultReminders(block.getBlockID()));
                seededBlockCount++;
            } else {
                List<Reminder> missing = buildMissingStartEndReminders(block.getBlockID(), existing);
                if (!missing.isEmpty()) {
                    toSave.addAll(missing);
                    seededBlockCount++;
                }
            }
        }
        if (!toSave.isEmpty()) {
            reminderRepository.saveAll(toSave);
        }
        return seededBlockCount;
    }

    // Automatically backfill existing blocks that lack start/end reminders once the app is ready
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
        List<Reminder> allReminders = reminderRepository.findAll();
        Map<Integer, List<Reminder>> remindersByBlock = new HashMap<>();
        if (allReminders != null) {
            for (Reminder reminder : allReminders) {
                if (reminder != null) {
                    remindersByBlock
                            .computeIfAbsent(reminder.getBlockID(), ignored -> new ArrayList<>())
                            .add(reminder);
                }
            }
        }

        List<Reminder> toSave = new ArrayList<>();
        int seededBlockCount = 0;
        for (TimeBlock block : allBlocks) {
            if (block == null || block.getBlockID() <= 0) {
                continue;
            }
            List<Reminder> existing = remindersByBlock.getOrDefault(block.getBlockID(), List.of());
            if (existing.isEmpty()) {
                toSave.addAll(buildDefaultReminders(block.getBlockID()));
                seededBlockCount++;
            } else {
                List<Reminder> missing = buildMissingStartEndReminders(block.getBlockID(), existing);
                if (!missing.isEmpty()) {
                    toSave.addAll(missing);
                    seededBlockCount++;
                }
            }
        }
        if (!toSave.isEmpty()) {
            reminderRepository.saveAll(toSave);
        }
        return seededBlockCount;
    }

    private List<Reminder> buildMissingStartEndReminders(int blockId, List<Reminder> existing) {
        boolean hasAtStart = false;
        boolean hasAtEnd = false;
        for (Reminder reminder : existing) {
            if (reminder == null || reminder.getOffsetMinutes() != 0) {
                continue;
            }
            String anchor = Reminder.normalizeAnchor(reminder.getAnchor());
            if (Reminder.ANCHOR_START.equals(anchor)) {
                hasAtStart = true;
            } else if (Reminder.ANCHOR_END.equals(anchor)) {
                hasAtEnd = true;
            }
        }
        List<Reminder> missing = new ArrayList<>();
        if (!hasAtStart) {
            missing.add(createDefaultReminder(blockId, 0, Reminder.ANCHOR_START));
        }
        if (!hasAtEnd) {
            missing.add(createDefaultReminder(blockId, 0, Reminder.ANCHOR_END));
        }
        return missing;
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
