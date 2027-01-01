package com.cituccs.studyflow.Entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(
        name = "submitted_schedule",
        indexes = {
                @Index(name = "idx_submitted_schedule_schedule_id", columnList = "schedule_id")
        }
)
public class SubmittedSchedule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private int submissionID;

    @Column(name = "schedule_id", nullable = false)
    private int scheduleID;

    private String inputFormat;

    @Column(columnDefinition = "TEXT")
    private String filePathOrText;

    @Column(columnDefinition = "MEDIUMTEXT")
    private String rawAiJson;

    private String parsingStatus;

    @Column(columnDefinition = "TEXT")
    private String errorMessage;

    private LocalDateTime submittedAt;

    @Transient
    private List<TimeBlock> parsedBlocks = new ArrayList<>();

    public SubmittedSchedule() {}

    public int getSubmissionID() {
        return submissionID;
    }

    public void setSubmissionID(int submissionID) {
        this.submissionID = submissionID;
    }

    public int getScheduleID() {
        return scheduleID;
    }

    public void setScheduleID(int scheduleID) {
        this.scheduleID = scheduleID;
    }

    public String getInputFormat() {
        return inputFormat;
    }

    public void setInputFormat(String inputFormat) {
        this.inputFormat = inputFormat;
    }

    public String getFilePathOrText() {
        return filePathOrText;
    }

    public void setFilePathOrText(String filePathOrText) {
        this.filePathOrText = filePathOrText;
    }

    public String getRawAiJson() {
        return rawAiJson;
    }

    public void setRawAiJson(String rawAiJson) {
        this.rawAiJson = rawAiJson;
    }

    public String getParsingStatus() {
        return parsingStatus;
    }

    public void setParsingStatus(String parsingStatus) {
        this.parsingStatus = parsingStatus;
    }


    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public LocalDateTime getSubmittedAt() {
        return submittedAt;
    }

    public void setSubmittedAt(LocalDateTime submittedAt) {
        this.submittedAt = submittedAt;
    }

    public List<TimeBlock> getParsedBlocks() {
        return parsedBlocks;
    }

    public void setParsedBlocks(List<TimeBlock> parsedBlocks) {
        this.parsedBlocks = parsedBlocks != null ? parsedBlocks : new ArrayList<>();
    }
}

