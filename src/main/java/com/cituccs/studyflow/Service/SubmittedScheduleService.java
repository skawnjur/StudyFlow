package com.cituccs.studyflow.Service;

import com.cituccs.studyflow.Entity.SubmittedSchedule;
import com.cituccs.studyflow.Repository.SubmittedScheduleRepository;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class SubmittedScheduleService {

    private final SubmittedScheduleRepository submittedScheduleRepository;

    public SubmittedScheduleService(SubmittedScheduleRepository submittedScheduleRepository) {
        this.submittedScheduleRepository = submittedScheduleRepository;
    }

    // UC-01: Process uploaded/pasted schedule using mock AI/OCR JSON (real Gemini AI plugs in here later)
    public SubmittedSchedule submitSchedule(int scheduleId, SubmittedSchedule submission) {
        String mockJson = generateMockAiJson();

        submission.setScheduleID(scheduleId);
        submission.setRawAiJson(mockJson);
        submission.setParsingStatus("COMPLETED");
        submission.setSubmittedAt(LocalDateTime.now());

        return submittedScheduleRepository.save(submission);
    }

    // Fetch all past schedule submissions for a given schedule
    public List<SubmittedSchedule> getSubmissionsBySchedule(int scheduleId) {
        return submittedScheduleRepository.findByScheduleID(scheduleId);
    }

    private String generateMockAiJson() {
        return "["
                + "{\"courseCode\":\"CSIT321\",\"title\":\"App Dev\",\"dayOfWeek\":\"MON\",\"startTime\":\"09:00:00\",\"endTime\":\"10:30:00\",\"roomLocation\":\"NGE 201\",\"verified\":false},"
                + "{\"courseCode\":\"CSIT340\",\"title\":\"Networking\",\"dayOfWeek\":\"WED\",\"startTime\":\"13:00:00\",\"endTime\":\"14:30:00\",\"roomLocation\":\"GLE 302\",\"verified\":false},"
                + "{\"courseCode\":\"CSIT360\",\"title\":\"AI Fundamentals\",\"dayOfWeek\":\"FRI\",\"startTime\":\"10:30:00\",\"endTime\":\"12:00:00\",\"roomLocation\":\"NGE 305\",\"verified\":false}"
                + "]";
    }
}
