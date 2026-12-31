package com.cituccs.studyflow.DTO;

import com.cituccs.studyflow.Entity.Schedule;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public class ScheduleRequest {

    private String title;

    public ScheduleRequest() {}

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public Schedule toEntity() {
        Schedule schedule = new Schedule();
        schedule.setTitle(title != null ? title.trim() : null);
        return schedule;
    }
}
