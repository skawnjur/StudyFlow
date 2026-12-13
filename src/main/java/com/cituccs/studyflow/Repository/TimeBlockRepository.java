package com.cituccs.studyflow.Repository;

import com.cituccs.studyflow.Entity.TimeBlock;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface TimeBlockRepository extends JpaRepository<TimeBlock, Integer> {
    List<TimeBlock> findByScheduleID(int scheduleID);
    List<TimeBlock> findByScheduleIDAndBlockTypeIgnoreCase(int scheduleID, String blockType);
}
