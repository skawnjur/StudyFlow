package com.cituccs.studyflow.Entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "reminder")
public class Reminder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private int reminderID;

    @Column(name = "block_id", nullable = false)
    private int blockID;

    public static final String ANCHOR_START = "START";
    public static final String ANCHOR_END = "END";

    private int offsetMinutes;
    @Column(length = 10)
    private String anchor = ANCHOR_START;
    @Transient
    @JsonIgnore
    private boolean anchorProvided = false;
    private boolean isSent;
    private LocalDate lastTriggeredForDate;
    private LocalDateTime lastTriggeredAt;

    public Reminder() {}

    public int getReminderID() {
        return reminderID;
    }

    public void setReminderID(int reminderID) {
        this.reminderID = reminderID;
    }

    public int getBlockID() {
        return blockID;
    }

    public void setBlockID(int blockID) {
        this.blockID = blockID;
    }

    public int getOffsetMinutes() {
        return offsetMinutes;
    }

    public void setOffsetMinutes(int offsetMinutes) {
        this.offsetMinutes = offsetMinutes;
    }

    public boolean isSent() {
        return isSent;
    }

    public void setSent(boolean sent) {
        isSent = sent;
    }

    public LocalDate getLastTriggeredForDate() {
        return lastTriggeredForDate;
    }

    public void setLastTriggeredForDate(LocalDate lastTriggeredForDate) {
        this.lastTriggeredForDate = lastTriggeredForDate;
    }

    public LocalDateTime getLastTriggeredAt() {
        return lastTriggeredAt;
    }

    public void setLastTriggeredAt(LocalDateTime lastTriggeredAt) {
        this.lastTriggeredAt = lastTriggeredAt;
    }

    public String getAnchor() {
        return anchor;
    }

    public void setAnchor(String anchor) {
        this.anchor = normalizeAnchor(anchor);
        this.anchorProvided = (anchor != null && !anchor.isBlank());
    }

    @JsonIgnore
    public boolean hasExplicitAnchor() {
        return anchorProvided;
    }

    @JsonIgnore
    public boolean isEndAnchor() {
        return ANCHOR_END.equals(normalizeAnchor(this.anchor));
    }

    public static String normalizeAnchor(String raw) {
        if (raw != null && ANCHOR_END.equalsIgnoreCase(raw.trim())) {
            return ANCHOR_END;
        }
        return ANCHOR_START;
    }
}
