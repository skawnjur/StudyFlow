package com.cituccs.studyflow.Repository;

import com.cituccs.studyflow.Entity.Schedule;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ScheduleRepository extends JpaRepository<Schedule, Integer> {
    List<Schedule> findByUser_UserID(int userId);
}
