package com.cituccs.studyflow.DTO;

import com.cituccs.studyflow.Entity.Reminder;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public class ReminderRequest {

    private int offsetMinutes;
    private String anchor;
    private boolean anchorProvided = false;

    public ReminderRequest() {}

    public int getOffsetMinutes() {
        return offsetMinutes;
    }

    public void setOffsetMinutes(int offsetMinutes) {
        this.offsetMinutes = offsetMinutes;
    }

    public String getAnchor() {
        return anchor;
    }

    public void setAnchor(String anchor) {
        this.anchor = anchor;
        this.anchorProvided = (anchor != null && !anchor.isBlank());
    }

    public Reminder toEntity() {
        Reminder reminder = new Reminder();
        reminder.setOffsetMinutes(this.offsetMinutes);
        if (this.anchorProvided) {
            reminder.setAnchor(this.anchor);
        }
        return reminder;
    }
}
