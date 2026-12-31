package com.cituccs.studyflow.Service;

import com.cituccs.studyflow.Entity.Schedule;
import com.cituccs.studyflow.Entity.TimeBlock;
import com.cituccs.studyflow.Repository.BlockNoteRepository;
import com.cituccs.studyflow.Repository.ScheduleRepository;
import com.cituccs.studyflow.Repository.SubmittedScheduleRepository;
import com.cituccs.studyflow.Repository.TimeBlockRepository;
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
    private final TimeBlockRepository timeBlockRepository;
    private final BlockNoteRepository blockNoteRepository;
    private final ReminderService reminderService;
    private final SubmittedScheduleRepository submittedScheduleRepository;

    public ScheduleService(ScheduleRepository scheduleRepository,
                           UserRepository userRepository,
                           TimeBlockRepository timeBlockRepository,
                           BlockNoteRepository blockNoteRepository,
                           ReminderService reminderService,
                           SubmittedScheduleRepository submittedScheduleRepository) {
        this.scheduleRepository = scheduleRepository;
        this.userRepository = userRepository;
        this.timeBlockRepository = timeBlockRepository;
        this.blockNoteRepository = blockNoteRepository;
        this.reminderService = reminderService;
        this.submittedScheduleRepository = submittedScheduleRepository;
    }

    // Create a new active schedule for an existing user and deactivate their older schedules
    @Transactional
    public Optional<Schedule> createSchedule(int userId, Schedule schedule) {
        if (schedule == null || schedule.getTitle() == null || schedule.getTitle().isBlank()) {
            throw new IllegalArgumentException("Schedule title is required");
        }
        return userRepository.findById(userId).map(user -> {
            List<Schedule> existing = scheduleRepository.findByUser_UserID(userId);
            for (Schedule s : existing) {
                s.setActive(false);
            }
            scheduleRepository.saveAll(existing);

            Schedule fresh = new Schedule();
            fresh.setTitle(schedule.getTitle().trim());
            fresh.setUser(user);
            fresh.setCreatedAt(LocalDateTime.now());
            fresh.setActive(true);
            return scheduleRepository.save(fresh);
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

    // Cascade-deletes child time blocks (plus their notes & reminders) and submissions before deleting the schedule
    @Transactional
    public boolean deleteSchedule(int scheduleId) {
        if (!scheduleRepository.existsById(scheduleId)) {
            return false;

        }
        List<TimeBlock> blocks = timeBlockRepository.findByScheduleID(scheduleId);
        for (TimeBlock block : blocks) {
            blockNoteRepository.deleteAll(blockNoteRepository.findByBlockID(block.getBlockID()));
            reminderService.deleteRemindersByBlockId(block.getBlockID());
        }
        timeBlockRepository.deleteAll(blocks);
        submittedScheduleRepository.deleteAll(submittedScheduleRepository.findByScheduleID(scheduleId));
        scheduleRepository.deleteById(scheduleId);
        return true;
    }
}
