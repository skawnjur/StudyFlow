package com.cituccs.studyflow.Service;

import com.cituccs.studyflow.Entity.Schedule;
import com.cituccs.studyflow.Repository.ScheduleRepository;
import com.cituccs.studyflow.Repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Service
public class ScheduleService {

    private final ScheduleRepository scheduleRepository;
    private final UserRepository userRepository;

    public ScheduleService(ScheduleRepository scheduleRepository, UserRepository userRepository) {
        this.scheduleRepository = scheduleRepository;
        this.userRepository = userRepository;
    }

    // Create a new schedule for an existing user (returns empty Optional if user doesn't exist)
    public Optional<Schedule> createSchedule(int userId, Schedule schedule) {
        return userRepository.findById(userId).map(user -> {
            schedule.setUser(user);
            schedule.setCreatedAt(LocalDateTime.now());
            schedule.setActive(true);
            return scheduleRepository.save(schedule);
        });
    }

    // Retrieve all schedules belonging to a user
    public List<Schedule> getUserSchedules(int userId) {
        return scheduleRepository.findByUser_UserID(userId);
    }

    // Activate one schedule and deactivate all other schedules for the same owner
    @Transactional
    public Optional<Schedule> activateSchedule(int scheduleId) {
        return scheduleRepository.findById(scheduleId).map(target -> {
            int ownerId = target.getUser().getUserID();
            List<Schedule> all = scheduleRepository.findByUser_UserID(ownerId);
            for (Schedule s : all) {
                s.setActive(s.getScheduleID() == scheduleId);
            }
            scheduleRepository.saveAll(all);
            return target;
        });
    }

    // Delete a schedule if it exists (returns true if deleted, false if not found)
    public boolean deleteSchedule(int scheduleId) {
        if (!scheduleRepository.existsById(scheduleId)) {
            return false;
        }
        scheduleRepository.deleteById(scheduleId);
        return true;
    }
}
