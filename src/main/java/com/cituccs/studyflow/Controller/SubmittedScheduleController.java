package com.cituccs.studyflow.Controller;

import com.cituccs.studyflow.Entity.SubmittedSchedule;
import com.cituccs.studyflow.Repository.SubmittedScheduleRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")
public class SubmittedScheduleController {

    @Autowired
    private SubmittedScheduleRepository submittedScheduleRepository;

    // UC-01: Save uploaded/pasted schedule & return mock AI/OCR JSON (real AI plugged in on Thursday)
    @PostMapping("/schedules/{scheduleId}/submit")
    public ResponseEntity<SubmittedSchedule> submitSchedule(@PathVariable int scheduleId,
                                                            @RequestBody SubmittedSchedule submission) {
        String mockJson = "["
                + "{\"courseCode\":\"CSIT321\",\"title\":\"App Dev\",\"dayOfWeek\":\"MON\",\"startTime\":\"09:00:00\",\"endTime\":\"10:30:00\",\"roomLocation\":\"NGE 201\",\"verified\":false},"
                + "{\"courseCode\":\"CSIT340\",\"title\":\"Networking\",\"dayOfWeek\":\"WED\",\"startTime\":\"13:00:00\",\"endTime\":\"14:30:00\",\"roomLocation\":\"GLE 302\",\"verified\":false},"
                + "{\"courseCode\":\"CSIT360\",\"title\":\"AI Fundamentals\",\"dayOfWeek\":\"FRI\",\"startTime\":\"10:30:00\",\"endTime\":\"12:00:00\",\"roomLocation\":\"NGE 305\",\"verified\":false}"
                + "]";

        submission.setScheduleID(scheduleId);
        submission.setRawAiJson(mockJson);
        submission.setParsingStatus("COMPLETED");
        submission.setSubmittedAt(LocalDateTime.now());

        return ResponseEntity.ok(submittedScheduleRepository.save(submission));
    }

    // Fetch all past schedule submissions for a given schedule
    @GetMapping("/schedules/{scheduleId}/submissions")
    public List<SubmittedSchedule> getSubmissions(@PathVariable int scheduleId) {
        return submittedScheduleRepository.findByScheduleID(scheduleId);
    }
}