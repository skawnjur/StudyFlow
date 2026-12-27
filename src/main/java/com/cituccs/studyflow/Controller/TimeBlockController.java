package com.cituccs.studyflow.Controller;

import com.cituccs.studyflow.DTO.RecoverySlotDTO;
import com.cituccs.studyflow.Entity.BlockNote;
import com.cituccs.studyflow.Entity.Reminder;
import com.cituccs.studyflow.Entity.TimeBlock;
import com.cituccs.studyflow.Service.ReminderService;
import com.cituccs.studyflow.Service.TimeBlockService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")
public class TimeBlockController {

    private final TimeBlockService timeBlockService;
    private final ReminderService reminderService;

    public TimeBlockController(TimeBlockService timeBlockService, ReminderService reminderService) {
        this.timeBlockService = timeBlockService;
        this.reminderService = reminderService;
    }

    // --- TIME BLOCKS (UC-02 & UC-03) ---

    @GetMapping("/schedules/{scheduleId}/blocks")
    public List<TimeBlock> getBlocksBySchedule(@PathVariable int scheduleId) {
        return timeBlockService.getBlocksBySchedule(scheduleId);
    }

    @PostMapping("/blocks")
    public ResponseEntity<?> createBlock(@RequestBody TimeBlock block) {
        try {
            return timeBlockService.createBlock(block)
                    .<ResponseEntity<?>>map(ResponseEntity::ok)
                    .orElseGet(() -> ResponseEntity.status(404).body(Map.of("error", "Schedule not found")));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @PutMapping("/blocks/{blockId}")
    public ResponseEntity<?> updateBlock(@PathVariable int blockId,
                                         @RequestBody TimeBlock updated) {
        try {
            return timeBlockService.updateBlock(blockId, updated)
                    .<ResponseEntity<?>>map(ResponseEntity::ok)
                    .orElseGet(() -> ResponseEntity.notFound().build());
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @PutMapping("/blocks/{blockId}/verify")
    public ResponseEntity<TimeBlock> verifyBlock(@PathVariable int blockId) {
        return timeBlockService.verifyBlock(blockId)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/blocks/{blockId}/recovery-slots")
    public ResponseEntity<?> getRecoverySlots(@PathVariable int blockId,
                                              @RequestParam String fromDay,
                                              @RequestParam(required = false) LocalTime fromTime,
                                              @RequestParam(defaultValue = "false") boolean sameDayOnly) {
        try {
            List<RecoverySlotDTO> slots = timeBlockService.findRecoverySlots(blockId, fromDay, fromTime, sameDayOnly);
            return ResponseEntity.ok(slots);
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @DeleteMapping("/blocks/{blockId}")
    public ResponseEntity<Void> deleteBlock(@PathVariable int blockId) {
        if (!timeBlockService.deleteBlock(blockId)) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.noContent().build();
    }

    // --- BLOCK NOTES (UC-04) ---

    @GetMapping("/blocks/{blockId}/notes")
    public List<BlockNote> getNotes(@PathVariable int blockId) {
        return timeBlockService.getNotesByBlock(blockId);
    }

    @PostMapping("/blocks/{blockId}/notes")
    public ResponseEntity<BlockNote> addNote(@PathVariable int blockId,
                                             @RequestBody BlockNote note) {
        return timeBlockService.addNote(blockId, note)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PutMapping("/notes/{noteId}/toggle")
    public ResponseEntity<BlockNote> toggleNote(@PathVariable int noteId) {
        return timeBlockService.toggleNote(noteId)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/notes/{noteId}")
    public ResponseEntity<Void> deleteNote(@PathVariable int noteId) {
        if (!timeBlockService.deleteNote(noteId)) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.noContent().build();
    }

    // --- REMINDERS (UC-04) ---

    @GetMapping("/schedules/{scheduleId}/reminders")
    public List<Reminder> getRemindersBySchedule(@PathVariable int scheduleId) {
        return reminderService.getRemindersBySchedule(scheduleId);
    }

    @PutMapping("/reminders/{reminderId}")
    public ResponseEntity<Reminder> updateReminder(@PathVariable int reminderId,
                                                   @RequestBody Reminder updated) {
        return reminderService.updateReminder(reminderId, updated)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/blocks/{blockId}/reminders")
    public List<Reminder> getReminders(@PathVariable int blockId) {
        return reminderService.getRemindersByBlock(blockId);
    }

    @PostMapping("/blocks/{blockId}/reminders")
    public ResponseEntity<Reminder> addReminder(@PathVariable int blockId,
                                                @RequestBody Reminder reminder) {
        return reminderService.addReminder(blockId, reminder)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/reminders/{reminderId}")
    public ResponseEntity<Void> deleteReminder(@PathVariable int reminderId) {
        if (!reminderService.deleteReminder(reminderId)) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.noContent().build();
    }
}