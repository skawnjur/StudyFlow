package com.cituccs.studyflow.Repository;

import com.cituccs.studyflow.Entity.Reminder;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ReminderRepository extends JpaRepository<Reminder, Integer> {
    List<Reminder> findByBlockID(int blockID);
}
