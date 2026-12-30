package com.cituccs.studyflow.DTO;

import com.cituccs.studyflow.Entity.SubmittedSchedule;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public class SubmittedScheduleRequest {

    private String inputFormat;
    private String filePathOrText;

    public SubmittedScheduleRequest() {}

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

    public SubmittedSchedule toEntity() {
        SubmittedSchedule submission = new SubmittedSchedule();
        submission.setInputFormat(this.inputFormat);
        submission.setFilePathOrText(this.filePathOrText);
        return submission;
    }
}
