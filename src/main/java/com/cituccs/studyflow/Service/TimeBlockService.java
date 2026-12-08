package com.cituccs.studyflow.Service;

import com.cituccs.studyflow.Entity.BlockNote;
import com.cituccs.studyflow.Entity.TimeBlock;
import com.cituccs.studyflow.Repository.BlockNoteRepository;
import com.cituccs.studyflow.Repository.TimeBlockRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Service
public class TimeBlockService {

    private final TimeBlockRepository timeBlockRepository;
    private final BlockNoteRepository blockNoteRepository;
    private final ReminderService reminderService;

    public TimeBlockService(TimeBlockRepository timeBlockRepository,
                            BlockNoteRepository blockNoteRepository,
                            ReminderService reminderService) {
        this.timeBlockRepository = timeBlockRepository;
        this.blockNoteRepository = blockNoteRepository;
        this.reminderService = reminderService;
    }

    // --- TIME BLOCKS (UC-02 & UC-03) ---

    public List<TimeBlock> getBlocksBySchedule(int scheduleId) {
        return timeBlockRepository.findByScheduleID(scheduleId);
    }

    // Returns empty Optional if scheduleID is invalid (<= 0)
    public Optional<TimeBlock> createBlock(TimeBlock block) {
        if (block.getScheduleID() <= 0) {
            return Optional.empty();
        }
        return Optional.of(timeBlockRepository.save(block));
    }

    public Optional<TimeBlock> updateBlock(int blockId, TimeBlock updated) {
        return timeBlockRepository.findById(blockId).map(existing -> {
            if (updated.getBlockType() != null) existing.setBlockType(updated.getBlockType());
            if (updated.getCourseCode() != null) existing.setCourseCode(updated.getCourseCode());
            if (updated.getTitle() != null) existing.setTitle(updated.getTitle());
            if (updated.getDayOfWeek() != null) existing.setDayOfWeek(updated.getDayOfWeek());
            if (updated.getStartTime() != null) existing.setStartTime(updated.getStartTime());
            if (updated.getEndTime() != null) existing.setEndTime(updated.getEndTime());
            if (updated.getRoomLocation() != null) existing.setRoomLocation(updated.getRoomLocation());
            if (updated.getPriorityLevel() != null) existing.setPriorityLevel(updated.getPriorityLevel());
            if (updated.getColorHex() != null) existing.setColorHex(updated.getColorHex());
            existing.setVerified(updated.isVerified());
            return timeBlockRepository.save(existing);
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
