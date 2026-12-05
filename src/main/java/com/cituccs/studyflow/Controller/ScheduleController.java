package com.cituccs.studyflow.Controller;

import com.cituccs.studyflow.Entity.Schedule;
import com.cituccs.studyflow.Repository.ScheduleRepository;
import com.cituccs.studyflow.Repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")
public class ScheduleController {

    @Autowired
    private ScheduleRepository scheduleRepository;

    @Autowired
    private UserRepository userRepository;

    @PostMapping("/users/{userId}/schedules")
    public ResponseEntity<Schedule> createSchedule(@PathVariable int userId, @RequestBody Schedule schedule) {
        return userRepository.findById(userId).map(user -> {
            schedule.setUser(user);
            schedule.setCreatedAt(LocalDateTime.now());
            schedule.setActive(true);
            return ResponseEntity.ok(scheduleRepository.save(schedule));
        }).orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/users/{userId}/schedules")
    public List<Schedule> getUserSchedules(@PathVariable int userId) {
        return scheduleRepository.findByUser_UserID(userId);
    }

    @PutMapping("/schedules/{scheduleId}/activate")
    public ResponseEntity<Schedule> activateSchedule(@PathVariable int scheduleId) {
        return scheduleRepository.findById(scheduleId).map(target -> {
            int ownerId = target.getUser().getUserID();
            List<Schedule> all = scheduleRepository.findByUser_UserID(ownerId);
            for (Schedule s : all) {
                s.setActive(s.getScheduleID() == scheduleId);
            }
            scheduleRepository.saveAll(all);
            return ResponseEntity.ok(target);
        }).orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/schedules/{scheduleId}")
    public ResponseEntity<Void> deleteSchedule(@PathVariable int scheduleId) {
        if (!scheduleRepository.existsById(scheduleId)) {
            return ResponseEntity.notFound().build();
        }
        scheduleRepository.deleteById(scheduleId);
        return ResponseEntity.noContent().build();
    }
}
