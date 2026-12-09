package com.cituccs.studyflow.Controller;

import com.cituccs.studyflow.Entity.SubmittedSchedule;
import com.cituccs.studyflow.Service.SubmittedScheduleService;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")
public class SubmittedScheduleController {

    private final SubmittedScheduleService submittedScheduleService;

    public SubmittedScheduleController(SubmittedScheduleService submittedScheduleService) {
        this.submittedScheduleService = submittedScheduleService;
    }

    // UC-01: Process pasted text schedule via Gemini OCR & save unverified TimeBlocks
    @PostMapping("/schedules/{scheduleId}/submit")
    public ResponseEntity<?> submitSchedule(@PathVariable int scheduleId,
                                            @RequestBody SubmittedSchedule submission) {
        return submittedScheduleService.submitSchedule(scheduleId, submission)
                .<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.status(404).body(Map.of("error", "Schedule not found")));
    }

    // UC-01: Process uploaded image (PNG/JPG/WEBP), PDF, or TXT/CSV schedule in memory
    @PostMapping(value = "/schedules/{scheduleId}/submit/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> submitFileSchedule(@PathVariable int scheduleId,
                                                @RequestParam("file") MultipartFile file) {
        try {
            return submittedScheduleService.submitFileSchedule(scheduleId, file)
                    .<ResponseEntity<?>>map(ResponseEntity::ok)
                    .orElseGet(() -> ResponseEntity.status(404).body(Map.of("error", "Schedule not found")));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    // Fetch all past schedule submissions for a given schedule
    @GetMapping("/schedules/{scheduleId}/submissions")
    public List<SubmittedSchedule> getSubmissions(@PathVariable int scheduleId) {
        return submittedScheduleService.getSubmissionsBySchedule(scheduleId);
    }
}