package com.cituccs.studyflow.Controller;

import com.cituccs.studyflow.DTO.BlockNoteRequest;
import com.cituccs.studyflow.DTO.RecoverySlotDTO;
import com.cituccs.studyflow.DTO.ReminderRequest;
import com.cituccs.studyflow.DTO.TimeBlockRequest;
import com.cituccs.studyflow.Entity.BlockNote;
import com.cituccs.studyflow.Entity.Reminder;
import com.cituccs.studyflow.Entity.TimeBlock;
import com.cituccs.studyflow.Security.OwnershipService;
import com.cituccs.studyflow.Security.SecurityUtils;
import com.cituccs.studyflow.Service.ReminderService;
import com.cituccs.studyflow.Service.TimeBlockService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class TimeBlockController {

    private final TimeBlockService timeBlockService;
    private final ReminderService reminderService;
    private final OwnershipService ownershipService;

    public TimeBlockController(TimeBlockService timeBlockService,
                               ReminderService reminderService,
                               OwnershipService ownershipService) {
        this.timeBlockService = timeBlockService;
        this.reminderService = reminderService;
        this.ownershipService = ownershipService;
    }

    // --- TIME BLOCKS (UC-02 & UC-03) ---

    @GetMapping("/schedules/{scheduleId}/blocks")
    public ResponseEntity<List<TimeBlock>> getBlocksBySchedule(@PathVariable int scheduleId) {
        if (!ownershipService.verifyScheduleOwnedIfPresent(scheduleId, SecurityUtils.requireCurrentUserId())) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(timeBlockService.getBlocksBySchedule(scheduleId));
    }

    @PostMapping("/blocks")
    public ResponseEntity<?> createBlock(@RequestBody TimeBlockRequest request) {
        int currentUserId = SecurityUtils.requireCurrentUserId();
        if (request == null || request.getScheduleID() <= 0) {
            return ResponseEntity.badRequest().body(Map.of("error", "A valid scheduleID is required."));
        }
        if (!ownershipService.verifyScheduleOwnedIfPresent(request.getScheduleID(), currentUserId)) {
            return ResponseEntity.status(404).body(Map.of("error", "Schedule not found"));
        }
        try {
            return timeBlockService.createBlock(request.toEntity())
                    .<ResponseEntity<?>>map(ResponseEntity::ok)
                    .orElseGet(() -> ResponseEntity.status(404).body(Map.of("error", "Schedule not found")));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @PutMapping("/blocks/{blockId}")
    public ResponseEntity<?> updateBlock(@PathVariable int blockId,
                                         @RequestBody TimeBlockRequest request) {
        if (ownershipService.findOwnedBlock(blockId, SecurityUtils.requireCurrentUserId()).isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        try {
            TimeBlock updated = request != null ? request.toEntity() : new TimeBlock();
            return timeBlockService.updateBlock(blockId, updated)
                    .<ResponseEntity<?>>map(ResponseEntity::ok)
                    .orElseGet(() -> ResponseEntity.notFound().build());
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @PutMapping("/blocks/{blockId}/verify")
    public ResponseEntity<TimeBlock> verifyBlock(@PathVariable int blockId) {
        if (ownershipService.findOwnedBlock(blockId, SecurityUtils.requireCurrentUserId()).isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        return timeBlockService.verifyBlock(blockId)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/blocks/{blockId}/recovery-slots")
    public ResponseEntity<?> getRecoverySlots(@PathVariable int blockId,
                                              @RequestParam String fromDay,
                                              @RequestParam(required = false) LocalTime fromTime,
                                              @RequestParam(defaultValue = "false") boolean sameDayOnly) {
        if (ownershipService.findOwnedBlock(blockId, SecurityUtils.requireCurrentUserId()).isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        try {
            List<RecoverySlotDTO> slots = timeBlockService.findRecoverySlots(blockId, fromDay, fromTime, sameDayOnly);
            return ResponseEntity.ok(slots);
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @DeleteMapping("/blocks/{blockId}")
    public ResponseEntity<Void> deleteBlock(@PathVariable int blockId) {
        if (ownershipService.findOwnedBlock(blockId, SecurityUtils.requireCurrentUserId()).isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        if (!timeBlockService.deleteBlock(blockId)) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.noContent().build();
    }

    // --- BLOCK NOTES (UC-04) ---

    @GetMapping("/blocks/{blockId}/notes")
    public ResponseEntity<List<BlockNote>> getNotes(@PathVariable int blockId) {
        if (ownershipService.findOwnedBlock(blockId, SecurityUtils.requireCurrentUserId()).isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(timeBlockService.getNotesByBlock(blockId));
    }

    @PostMapping("/blocks/{blockId}/notes")
    public ResponseEntity<BlockNote> addNote(@PathVariable int blockId,
                                             @RequestBody BlockNoteRequest request) {
        if (ownershipService.findOwnedBlock(blockId, SecurityUtils.requireCurrentUserId()).isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        BlockNote note = request != null ? request.toEntity() : new BlockNote();
        return timeBlockService.addNote(blockId, note)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PutMapping("/notes/{noteId}/toggle")
    public ResponseEntity<BlockNote> toggleNote(@PathVariable int noteId) {
        if (ownershipService.findOwnedNote(noteId, SecurityUtils.requireCurrentUserId()).isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        return timeBlockService.toggleNote(noteId)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/notes/{noteId}")
    public ResponseEntity<Void> deleteNote(@PathVariable int noteId) {
        if (ownershipService.findOwnedNote(noteId, SecurityUtils.requireCurrentUserId()).isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        if (!timeBlockService.deleteNote(noteId)) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.noContent().build();
    }

    // --- REMINDERS (UC-04) ---

    @GetMapping("/schedules/{scheduleId}/reminders")
    public ResponseEntity<List<Reminder>> getRemindersBySchedule(@PathVariable int scheduleId) {
        if (!ownershipService.verifyScheduleOwnedIfPresent(scheduleId, SecurityUtils.requireCurrentUserId())) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(reminderService.getRemindersBySchedule(scheduleId));
    }

    @PutMapping("/reminders/{reminderId}")
    public ResponseEntity<?> updateReminder(@PathVariable int reminderId,
                                            @RequestBody ReminderRequest request) {
        if (ownershipService.findOwnedReminder(reminderId, SecurityUtils.requireCurrentUserId()).isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        try {
            Reminder updated = request != null ? request.toEntity() : null;
            return reminderService.updateReminder(reminderId, updated)
                    .<ResponseEntity<?>>map(ResponseEntity::ok)
                    .orElseGet(() -> ResponseEntity.notFound().build());
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @GetMapping("/blocks/{blockId}/reminders")
    public ResponseEntity<List<Reminder>> getReminders(@PathVariable int blockId) {
        if (ownershipService.findOwnedBlock(blockId, SecurityUtils.requireCurrentUserId()).isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(reminderService.getRemindersByBlock(blockId));
    }

    @PostMapping("/blocks/{blockId}/reminders")
    public ResponseEntity<?> addReminder(@PathVariable int blockId,
                                         @RequestBody ReminderRequest request) {
        if (ownershipService.findOwnedBlock(blockId, SecurityUtils.requireCurrentUserId()).isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        try {
            Reminder reminder = request != null ? request.toEntity() : null;
            return reminderService.addReminder(blockId, reminder)
                    .<ResponseEntity<?>>map(ResponseEntity::ok)
                    .orElseGet(() -> ResponseEntity.notFound().build());
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @DeleteMapping("/reminders/{reminderId}")
    public ResponseEntity<Void> deleteReminder(@PathVariable int reminderId) {
        if (ownershipService.findOwnedReminder(reminderId, SecurityUtils.requireCurrentUserId()).isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        if (!reminderService.deleteReminder(reminderId)) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.noContent().build();
    }
}
