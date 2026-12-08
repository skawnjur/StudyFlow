package com.cituccs.studyflow.Controller;

import com.cituccs.studyflow.Entity.SubmittedSchedule;
import com.cituccs.studyflow.Service.SubmittedScheduleService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")
public class SubmittedScheduleController {

    private final SubmittedScheduleService submittedScheduleService;

    public SubmittedScheduleController(SubmittedScheduleService submittedScheduleService) {
        this.submittedScheduleService = submittedScheduleService;
    }

    // UC-01: Save uploaded/pasted schedule & return mock AI/OCR JSON
    @PostMapping("/schedules/{scheduleId}/submit")
    public ResponseEntity<SubmittedSchedule> submitSchedule(@PathVariable int scheduleId,
                                                            @RequestBody SubmittedSchedule submission) {
        SubmittedSchedule saved = submittedScheduleService.submitSchedule(scheduleId, submission);
        return ResponseEntity.ok(saved);
    }

    // Fetch all past schedule submissions for a given schedule
    @GetMapping("/schedules/{scheduleId}/submissions")
    public List<SubmittedSchedule> getSubmissions(@PathVariable int scheduleId) {
        return submittedScheduleService.getSubmissionsBySchedule(scheduleId);
    }
}