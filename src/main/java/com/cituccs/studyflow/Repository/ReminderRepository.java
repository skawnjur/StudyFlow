package com.cituccs.studyflow.Repository;

import com.cituccs.studyflow.DTO.ActiveReminderCandidate;
import com.cituccs.studyflow.Entity.Reminder;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public interface ReminderRepository extends JpaRepository<Reminder, Integer> {
    List<Reminder> findByBlockID(int blockID);

    @Query("SELECT r FROM Reminder r JOIN TimeBlock tb ON r.blockID = tb.blockID WHERE tb.scheduleID = :scheduleId")
    List<Reminder> findByScheduleID(@Param("scheduleId") int scheduleId);

    @Query("SELECT DISTINCT r.blockID FROM Reminder r")
    List<Integer> findDistinctBlockIdsWithReminders();

    @Query("""
            SELECT new com.cituccs.studyflow.DTO.ActiveReminderCandidate(r, tb, s.user.userID, s.isActive)
            FROM Reminder r
            JOIN TimeBlock tb ON r.blockID = tb.blockID
            JOIN Schedule s ON tb.scheduleID = s.scheduleID
            WHERE s.isActive = true
            """)
    List<ActiveReminderCandidate> findActiveScheduleReminders();

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Transactional
    @Query("""
            UPDATE Reminder r
            SET r.lastTriggeredForDate = :occurrenceDate,
                r.lastTriggeredAt = :claimedAt
            WHERE r.reminderID = :reminderId
              AND (r.lastTriggeredForDate IS NULL OR r.lastTriggeredForDate <> :occurrenceDate)
            """)
    int claimOccurrence(@Param("reminderId") int reminderId,
                        @Param("occurrenceDate") LocalDate occurrenceDate,
                        @Param("claimedAt") LocalDateTime claimedAt);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Transactional
    @Query("""
            UPDATE Reminder r
            SET r.isSent = true,
                r.lastTriggeredAt = :sentAt
            WHERE r.reminderID = :reminderId
              AND r.lastTriggeredForDate = :occurrenceDate
            """)
    int markOccurrenceSent(@Param("reminderId") int reminderId,
                           @Param("occurrenceDate") LocalDate occurrenceDate,
                           @Param("sentAt") LocalDateTime sentAt);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Transactional
    @Query("""
            UPDATE Reminder r
            SET r.lastTriggeredForDate = :previousDate,
                r.lastTriggeredAt = :previousAt
            WHERE r.reminderID = :reminderId
              AND r.lastTriggeredForDate = :occurrenceDate
            """)
    int releaseOccurrenceClaim(@Param("reminderId") int reminderId,
                               @Param("occurrenceDate") LocalDate occurrenceDate,
                               @Param("previousDate") LocalDate previousDate,
                               @Param("previousAt") LocalDateTime previousAt);
}
