package com.cituccs.studyflow.Entity;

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

    private int offsetMinutes;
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
}
