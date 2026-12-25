package com.cituccs.studyflow.Service;

import com.cituccs.studyflow.Entity.BlockNote;
import com.cituccs.studyflow.Entity.TimeBlock;
import com.cituccs.studyflow.Repository.BlockNoteRepository;
import com.cituccs.studyflow.Repository.ScheduleRepository;
import com.cituccs.studyflow.Repository.TimeBlockRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

@Service
public class TimeBlockService {

    private static final Set<String> VALID_PRIORITIES = Set.of("HIGH", "MED", "LOW", "NONE");

    private final TimeBlockRepository timeBlockRepository;
    private final BlockNoteRepository blockNoteRepository;
    private final ReminderService reminderService;
    private final ScheduleRepository scheduleRepository;

    public TimeBlockService(TimeBlockRepository timeBlockRepository,
                            BlockNoteRepository blockNoteRepository,
                            ReminderService reminderService,
                            ScheduleRepository scheduleRepository) {
        this.timeBlockRepository = timeBlockRepository;
        this.blockNoteRepository = blockNoteRepository;
        this.reminderService = reminderService;
        this.scheduleRepository = scheduleRepository;
    }

    // --- TIME BLOCKS (UC-02 & UC-03) ---

    public List<TimeBlock> getBlocksBySchedule(int scheduleId) {
        return timeBlockRepository.findByScheduleID(scheduleId);
    }

    // Validates scheduleID & time range; returns empty Optional if schedule does not exist
    public Optional<TimeBlock> createBlock(TimeBlock block) {
        if (block == null || block.getScheduleID() <= 0) {
            throw new IllegalArgumentException("A valid scheduleID is required.");
        }
        validateTimeRange(block.getStartTime(), block.getEndTime(), block.getBlockType());
        if (!scheduleRepository.existsById(block.getScheduleID())) {
            return Optional.empty();
        }

        block.setPriorityLevel(normalizePriorityLevel(block.getPriorityLevel()));
        TimeBlock saved = timeBlockRepository.save(block);
        reminderService.createDefaultRemindersForBlocks(List.of(saved));
        return Optional.of(saved);
    }

    public Optional<TimeBlock> updateBlock(int blockId, TimeBlock updated) {
        return timeBlockRepository.findById(blockId).map(existing -> {
            String effectiveType = updated.getBlockType() != null ? updated.getBlockType() : existing.getBlockType();
            LocalTime effectiveStart = updated.getStartTime() != null ? updated.getStartTime() : existing.getStartTime();
            LocalTime effectiveEnd = updated.getEndTime() != null ? updated.getEndTime() : existing.getEndTime();
            validateTimeRange(effectiveStart, effectiveEnd, effectiveType);

            boolean scheduleTimingChanged =
                    (updated.getDayOfWeek() != null && !updated.getDayOfWeek().equals(existing.getDayOfWeek()))
                    || (updated.getStartTime() != null && !updated.getStartTime().equals(existing.getStartTime()))
                    || (updated.getEndTime() != null && !updated.getEndTime().equals(existing.getEndTime()));

            if (updated.getBlockType() != null) existing.setBlockType(updated.getBlockType());
            if (updated.getCourseCode() != null) existing.setCourseCode(updated.getCourseCode());
            if (updated.getTitle() != null) existing.setTitle(updated.getTitle());
            if (updated.getDayOfWeek() != null) existing.setDayOfWeek(updated.getDayOfWeek());
            if (updated.getStartTime() != null) existing.setStartTime(updated.getStartTime());
            if (updated.getEndTime() != null) existing.setEndTime(updated.getEndTime());
            if (updated.getRoomLocation() != null) existing.setRoomLocation(updated.getRoomLocation());
            if (updated.getPriorityLevel() != null) {
                existing.setPriorityLevel(normalizePriorityLevel(updated.getPriorityLevel()));
            }
            if (updated.getColorHex() != null) existing.setColorHex(updated.getColorHex());
            // Preserve existing.isVerified() so normal edits never silently un-verify a block; use /verify instead
            TimeBlock saved = timeBlockRepository.save(existing);
            if (scheduleTimingChanged) {
                reminderService.resetTriggersForBlock(blockId);
            }
            return saved;
        });
    }

    public Optional<TimeBlock> verifyBlock(int blockId) {
        return timeBlockRepository.findById(blockId).map(block -> {
            block.setVerified(true);
            return timeBlockRepository.save(block);
        });
    }

    // Cascade-deletes child notes and reminders atomically before deleting the block
    @Transactional
    public boolean deleteBlock(int blockId) {
        if (!timeBlockRepository.existsById(blockId)) {
            return false;
        }
        blockNoteRepository.deleteAll(blockNoteRepository.findByBlockID(blockId));
        reminderService.deleteRemindersByBlockId(blockId);
        timeBlockRepository.deleteById(blockId);
        return true;
    }

    private static final int MAX_OVERNIGHT_SECONDS = 12 * 60 * 60;

    private void validateTimeRange(LocalTime startTime, LocalTime endTime, String blockType) {
        if (startTime == null || endTime == null) {
            throw new IllegalArgumentException("Both startTime and endTime are required.");
        }
        if (startTime.equals(endTime)) {
            throw new IllegalArgumentException("endTime must be different from startTime.");
        }
        if ("CLASS".equalsIgnoreCase(blockType) && !startTime.isBefore(endTime)) {
            throw new IllegalArgumentException("endTime must be after startTime.");
        }
        if (endTime.isBefore(startTime)) {
            int overnightSeconds = endTime.toSecondOfDay() + 24 * 60 * 60 - startTime.toSecondOfDay();
            if (overnightSeconds > MAX_OVERNIGHT_SECONDS) {
                throw new IllegalArgumentException("Overnight blocks cannot exceed 12 hours.");
            }
        }
    }

    private String normalizePriorityLevel(String raw) {
        if (raw == null || raw.isBlank()) {
            return "NONE";
        }
        String upper = raw.trim().toUpperCase(Locale.ENGLISH);
        if ("MEDIUM".equals(upper)) {
            return "MED";
        }
        if (VALID_PRIORITIES.contains(upper)) {
            return upper;
        }
        throw new IllegalArgumentException("priorityLevel must be one of: HIGH, MED, LOW, NONE.");
    }

    // --- BLOCK NOTES (UC-04) ---

    public List<BlockNote> getNotesByBlock(int blockId) {
        return blockNoteRepository.findByBlockID(blockId);
    }

    public Optional<BlockNote> addNote(int blockId, BlockNote note) {
        if (!timeBlockRepository.existsById(blockId)) {
            return Optional.empty();
        }
        note.setBlockID(blockId);
        return Optional.of(blockNoteRepository.save(note));
    }

    public Optional<BlockNote> toggleNote(int noteId) {
        return blockNoteRepository.findById(noteId).map(note -> {
            note.setCompleted(!note.isCompleted());
            return blockNoteRepository.save(note);
        });
    }

    public boolean deleteNote(int noteId) {
        if (!blockNoteRepository.existsById(noteId)) {
            return false;
        }
        blockNoteRepository.deleteById(noteId);
        return true;
    }
}
