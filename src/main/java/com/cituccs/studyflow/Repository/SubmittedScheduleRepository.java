package com.cituccs.studyflow.Repository;
import com.cituccs.studyflow.Entity.SubmittedSchedule;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface SubmittedScheduleRepository extends JpaRepository<SubmittedSchedule, Integer> {
    List<SubmittedSchedule> findByScheduleID(int scheduleID);
}
