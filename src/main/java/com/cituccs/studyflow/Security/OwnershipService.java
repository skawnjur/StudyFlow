package com.cituccs.studyflow.Security;

import com.cituccs.studyflow.Entity.BlockNote;
import com.cituccs.studyflow.Entity.Reminder;
import com.cituccs.studyflow.Entity.Schedule;
import com.cituccs.studyflow.Entity.TimeBlock;
import com.cituccs.studyflow.Repository.BlockNoteRepository;
import com.cituccs.studyflow.Repository.ReminderRepository;
import com.cituccs.studyflow.Repository.ScheduleRepository;
import com.cituccs.studyflow.Repository.TimeBlockRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * Central ownership checker for StudyFlow's resource hierarchy:
 * User -> Schedule -> TimeBlock -> (BlockNote | Reminder | SubmittedSchedule).
 *
 * Returns Optional.empty() when a resource does not exist (so controllers can return 404),
 * and throws AccessDeniedException (403 Forbidden) when the resource belongs to another user.
 */
@Service
public class OwnershipService {

    private final ScheduleRepository scheduleRepository;
    private final TimeBlockRepository timeBlockRepository;
    private final BlockNoteRepository blockNoteRepository;
    private final ReminderRepository reminderRepository;

    public OwnershipService(ScheduleRepository scheduleRepository,
                            TimeBlockRepository timeBlockRepository,
                            BlockNoteRepository blockNoteRepository,
                            ReminderRepository reminderRepository) {
        this.scheduleRepository = scheduleRepository;
        this.timeBlockRepository = timeBlockRepository;
        this.blockNoteRepository = blockNoteRepository;
        this.reminderRepository = reminderRepository;
    }

    public void assertSameUser(int authenticatedUserId, int targetUserId) {
        if (authenticatedUserId != targetUserId) {
            throw new AccessDeniedException("You do not have permission to access another user's resources.");
        }
    }

    public Optional<Schedule> findOwnedSchedule(int scheduleId, int authenticatedUserId) {
        Optional<Schedule> scheduleOpt = scheduleRepository.findById(scheduleId);
        if (scheduleOpt.isEmpty()) {
            return Optional.empty();
        }
        Schedule schedule = scheduleOpt.get();
        if (schedule.getUser() == null || schedule.getUser().getUserID() != authenticatedUserId) {
            throw new AccessDeniedException("You do not have permission to access this schedule.");
        }
        return Optional.of(schedule);
    }

    public boolean verifyScheduleOwnedIfPresent(int scheduleId, int authenticatedUserId) {
        return findOwnedSchedule(scheduleId, authenticatedUserId).isPresent();
    }

    public Optional<TimeBlock> findOwnedBlock(int blockId, int authenticatedUserId) {
        Optional<TimeBlock> blockOpt = timeBlockRepository.findById(blockId);
        if (blockOpt.isEmpty()) {
            return Optional.empty();
        }
        TimeBlock block = blockOpt.get();
        if (!verifyScheduleOwnedIfPresent(block.getScheduleID(), authenticatedUserId)) {
            throw new AccessDeniedException("You do not have permission to access this time block.");
        }
        return Optional.of(block);
    }

    public Optional<BlockNote> findOwnedNote(int noteId, int authenticatedUserId) {
        Optional<BlockNote> noteOpt = blockNoteRepository.findById(noteId);
        if (noteOpt.isEmpty()) {
            return Optional.empty();
        }
        BlockNote note = noteOpt.get();
        if (findOwnedBlock(note.getBlockID(), authenticatedUserId).isEmpty()) {
            throw new AccessDeniedException("You do not have permission to access this note.");
        }
        return Optional.of(note);
    }

    public Optional<Reminder> findOwnedReminder(int reminderId, int authenticatedUserId) {
        Optional<Reminder> reminderOpt = reminderRepository.findById(reminderId);
        if (reminderOpt.isEmpty()) {
            return Optional.empty();
        }
        Reminder reminder = reminderOpt.get();
        if (findOwnedBlock(reminder.getBlockID(), authenticatedUserId).isEmpty()) {
            throw new AccessDeniedException("You do not have permission to access this reminder.");
        }
        return Optional.of(reminder);
    }
}
