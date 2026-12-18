package com.cituccs.studyflow.Service;

import com.cituccs.studyflow.Entity.Reminder;
import com.cituccs.studyflow.Repository.ReminderRepository;
import com.cituccs.studyflow.Repository.TimeBlockRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
public class ReminderService {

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
}
