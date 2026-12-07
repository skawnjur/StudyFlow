package com.cituccs.studyflow.Entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

    @Entity
    @Table(name = "submitted_schedule")
    public class SubmittedSchedule {

        @Id
        @GeneratedValue(strategy = GenerationType.IDENTITY)
        private int submissionID;

        @Column(name = "schedule_id", nullable = false)
        private int scheduleID;

        private String inputFormat;

        @Column(columnDefinition = "TEXT")
        private String filePathOrText;

        @Column(columnDefinition = "TEXT")
        private String rawAiJson;

        private String parsingStatus;
        private LocalDateTime submittedAt;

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

        public LocalDateTime getSubmittedAt() {
            return submittedAt;
        }

        public void setSubmittedAt(LocalDateTime submittedAt) {
            this.submittedAt = submittedAt;
        }
    }

