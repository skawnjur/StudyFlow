package com.cituccs.studyflow.Controller;

import com.cituccs.studyflow.Entity.BlockNote;
import com.cituccs.studyflow.Entity.Reminder;
import com.cituccs.studyflow.Entity.TimeBlock;
import com.cituccs.studyflow.Repository.BlockNoteRepository;
import com.cituccs.studyflow.Repository.ReminderRepository;
import com.cituccs.studyflow.Repository.TimeBlockRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")
public class TimeBlockController {

    @Autowired
    private TimeBlockRepository timeBlockRepository;

    @Autowired
    private BlockNoteRepository blockNoteRepository;

    @Autowired
    private ReminderRepository reminderRepository;

    // --- TIME BLOCKS (UC-02 & UC-03) ---

    @GetMapping("/schedules/{scheduleId}/blocks")
    public List<TimeBlock> getBlocksBySchedule(@PathVariable int scheduleId) {
        return timeBlockRepository.findByScheduleID(scheduleId);
    }

    @PostMapping("/blocks")
    public ResponseEntity<TimeBlock> createBlock(@RequestBody TimeBlock block) {
        if (block.getScheduleID() <= 0) {
            return ResponseEntity.badRequest().build();
        }
        return ResponseEntity.ok(timeBlockRepository.save(block));
    }

    @PutMapping("/blocks/{blockId}")
    public ResponseEntity<TimeBlock> updateBlock(@PathVariable int blockId,
                                                 @RequestBody TimeBlock updated) {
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
            return ResponseEntity.ok(timeBlockRepository.save(existing));
        }).orElse(ResponseEntity.notFound().build());
    }

    @PutMapping("/blocks/{blockId}/verify")
    public ResponseEntity<TimeBlock> verifyBlock(@PathVariable int blockId) {
        return timeBlockRepository.findById(blockId).map(block -> {
            block.setVerified(true);
            return ResponseEntity.ok(timeBlockRepository.save(block));
        }).orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/blocks/{blockId}")
    public ResponseEntity<Void> deleteBlock(@PathVariable int blockId) {
        if (!timeBlockRepository.existsById(blockId)) {
            return ResponseEntity.notFound().build();
        }
        blockNoteRepository.deleteAll(blockNoteRepository.findByBlockID(blockId));
        reminderRepository.deleteAll(reminderRepository.findByBlockID(blockId));
        timeBlockRepository.deleteById(blockId);
        return ResponseEntity.noContent().build();
    }

    // --- BLOCK NOTES (UC-04) ---

    @GetMapping("/blocks/{blockId}/notes")
    public List<BlockNote> getNotes(@PathVariable int blockId) {
        return blockNoteRepository.findByBlockID(blockId);
    }

    @PostMapping("/blocks/{blockId}/notes")
    public ResponseEntity<BlockNote> addNote(@PathVariable int blockId,
                                             @RequestBody BlockNote note) {
        if (!timeBlockRepository.existsById(blockId)) {
            return ResponseEntity.notFound().build();
        }
        note.setBlockID(blockId);
        return ResponseEntity.ok(blockNoteRepository.save(note));
    }

    @PutMapping("/notes/{noteId}/toggle")
    public ResponseEntity<BlockNote> toggleNote(@PathVariable int noteId) {
        return blockNoteRepository.findById(noteId).map(note -> {
            note.setCompleted(!note.isCompleted());
            return ResponseEntity.ok(blockNoteRepository.save(note));
        }).orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/notes/{noteId}")
    public ResponseEntity<Void> deleteNote(@PathVariable int noteId) {
        if (!blockNoteRepository.existsById(noteId)) {
            return ResponseEntity.notFound().build();
        }
        blockNoteRepository.deleteById(noteId);
        return ResponseEntity.noContent().build();
    }

    // --- REMINDERS (UC-04) ---
    @PutMapping("/reminders/{reminderId}")
    public ResponseEntity<Reminder> updateReminder(@PathVariable int reminderId, @RequestBody  Reminder updated) {
        return reminderRepository.findById(reminderId).map(existing -> {
            existing.setOffsetMinutes((updated.getOffsetMinutes()));
            existing.setSent(false); // Reset so the newly updated reminder will trigger
            return ResponseEntity.ok(reminderRepository.save(existing));
        }).orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/blocks/{blockId}/reminders")
    public List<Reminder> getReminders(@PathVariable int blockId) {
        return reminderRepository.findByBlockID(blockId);
    }

    @PostMapping("/blocks/{blockId}/reminders")
    public ResponseEntity<Reminder> addReminder(@PathVariable int blockId,
                                                @RequestBody Reminder reminder) {
        if (!timeBlockRepository.existsById(blockId)) {
            return ResponseEntity.notFound().build();
        }
        reminder.setBlockID(blockId);
        return ResponseEntity.ok(reminderRepository.save(reminder));
    }

    @DeleteMapping("/reminders/{reminderId}")
    public ResponseEntity<Void> deleteReminder(@PathVariable int reminderId) {
        if (!reminderRepository.existsById(reminderId)) {
            return ResponseEntity.notFound().build();
        }
        reminderRepository.deleteById(reminderId);
        return ResponseEntity.noContent().build();
    }
}