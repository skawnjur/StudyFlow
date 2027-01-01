package com.cituccs.studyflow.Controller;

import com.cituccs.studyflow.DTO.ImportConfirmRequest;
import com.cituccs.studyflow.DTO.SubmittedScheduleRequest;
import com.cituccs.studyflow.Entity.SubmittedSchedule;
import com.cituccs.studyflow.Entity.TimeBlock;
import com.cituccs.studyflow.Security.OwnershipService;
import com.cituccs.studyflow.Security.SecurityUtils;
import com.cituccs.studyflow.Service.SubmittedScheduleService;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class SubmittedScheduleController {

    private final SubmittedScheduleService submittedScheduleService;
    private final OwnershipService ownershipService;

    public SubmittedScheduleController(SubmittedScheduleService submittedScheduleService,
                                       OwnershipService ownershipService) {
        this.submittedScheduleService = submittedScheduleService;
        this.ownershipService = ownershipService;
    }

    // UC-01: Process pasted text schedule via Gemini OCR (previewOnly=true skips persisting TimeBlocks until user confirms)
    @PostMapping("/schedules/{scheduleId}/submit")
    public ResponseEntity<?> submitSchedule(@PathVariable int scheduleId,
                                            @RequestBody SubmittedScheduleRequest request,
                                            @RequestParam(name = "replaceExisting", defaultValue = "true") boolean replaceExisting,
                                            @RequestParam(name = "previewOnly", defaultValue = "false") boolean previewOnly) {
        if (!ownershipService.verifyScheduleOwnedIfPresent(scheduleId, SecurityUtils.requireCurrentUserId())) {
            return ResponseEntity.status(404).body(Map.of("error", "Schedule not found"));
        }
        SubmittedSchedule submission = request != null ? request.toEntity() : null;
        try {
            return submittedScheduleService.submitSchedule(scheduleId, submission, replaceExisting, previewOnly)
                    .<ResponseEntity<?>>map(this::toSubmissionResponse)
                    .orElseGet(() -> ResponseEntity.status(404).body(Map.of("error", "Schedule not found")));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    // UC-01: Process uploaded image (PNG/JPG/WEBP), PDF, or TXT/CSV schedule in memory
    @PostMapping(value = "/schedules/{scheduleId}/submit/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> submitFileSchedule(@PathVariable int scheduleId,
                                                @RequestParam("file") MultipartFile file,
                                                @RequestParam(name = "replaceExisting", defaultValue = "true") boolean replaceExisting,
                                                @RequestParam(name = "previewOnly", defaultValue = "false") boolean previewOnly) {
        if (!ownershipService.verifyScheduleOwnedIfPresent(scheduleId, SecurityUtils.requireCurrentUserId())) {
            return ResponseEntity.status(404).body(Map.of("error", "Schedule not found"));
        }
        try {
            return submittedScheduleService.submitFileSchedule(scheduleId, file, replaceExisting, previewOnly)
                    .<ResponseEntity<?>>map(this::toSubmissionResponse)
                    .orElseGet(() -> ResponseEntity.status(404).body(Map.of("error", "Schedule not found")));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    // UC-02: Atomically confirm reviewed AI-imported blocks (optionally replacing existing CLASS blocks)
    @PostMapping("/schedules/{scheduleId}/import/confirm")
    public ResponseEntity<?> confirmImportedBlocks(@PathVariable int scheduleId,
                                                   @RequestBody ImportConfirmRequest request) {
        if (!ownershipService.verifyScheduleOwnedIfPresent(scheduleId, SecurityUtils.requireCurrentUserId())) {
            return ResponseEntity.status(404).body(Map.of("error", "Schedule not found"));
        }
        if (request == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Import confirmation payload is required."));
        }
        try {
            return submittedScheduleService
                    .confirmImportedBlocks(scheduleId, request.getBlocks(), request.isReplaceExisting())
                    .<ResponseEntity<?>>map(ResponseEntity::ok)
                    .orElseGet(() -> ResponseEntity.status(404).body(Map.of("error", "Schedule not found")));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    // Fetch all past schedule submissions for a given schedule
    @GetMapping("/schedules/{scheduleId}/submissions")
    public ResponseEntity<List<SubmittedSchedule>> getSubmissions(@PathVariable int scheduleId) {
        if (!ownershipService.verifyScheduleOwnedIfPresent(scheduleId, SecurityUtils.requireCurrentUserId())) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(submittedScheduleService.getSubmissionsBySchedule(scheduleId));
    }

    // Return 422 Unprocessable Entity when AI parsing fails, while still returning the saved record & errorMessage
    private ResponseEntity<?> toSubmissionResponse(SubmittedSchedule result) {
        if ("FAILED".equalsIgnoreCase(result.getParsingStatus())) {
            return ResponseEntity.status(422).body(result);
        }
        return ResponseEntity.ok(result);
    }
}
