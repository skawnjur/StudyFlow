package com.cituccs.studyflow.DTO;

import com.cituccs.studyflow.Entity.Reminder;
import com.cituccs.studyflow.Entity.TimeBlock;

// Projection returned by a single JOIN query for active-schedule reminders to avoid N+1 queries
public class ActiveReminderCandidate {

    private final Reminder reminder;
    private final TimeBlock timeBlock;
    private final int userID;
    private final boolean scheduleActive;

    public ActiveReminderCandidate(Reminder reminder, TimeBlock timeBlock, int userID) {
        this(reminder, timeBlock, userID, true);
    }

    public ActiveReminderCandidate(Reminder reminder, TimeBlock timeBlock, int userID, boolean scheduleActive) {
        this.reminder = reminder;
        this.timeBlock = timeBlock;
        this.userID = userID;
        this.scheduleActive = scheduleActive;
    }

    public Reminder getReminder() {
        return reminder;
    }

    public TimeBlock getTimeBlock() {
        return timeBlock;
    }

    public int getUserID() {
        return userID;
    }

    public boolean isScheduleActive() {
        return scheduleActive;
    }
}
