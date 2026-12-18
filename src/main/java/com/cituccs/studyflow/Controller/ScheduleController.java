package com.cituccs.studyflow.Controller;

import com.cituccs.studyflow.Entity.Schedule;
import com.cituccs.studyflow.Service.ScheduleService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")
public class ScheduleController {

    private final ScheduleService scheduleService;

    public ScheduleController(ScheduleService scheduleService) {
        this.scheduleService = scheduleService;
    }

    @PostMapping("/users/{userId}/schedules")
    public ResponseEntity<Schedule> createSchedule(@PathVariable int userId, @RequestBody Schedule schedule) {
        return scheduleService.createSchedule(userId, schedule)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/users/{userId}/schedules")
    public List<Schedule> getUserSchedules(@PathVariable int userId) {
        return scheduleService.getUserSchedules(userId);
    }

    @PutMapping("/schedules/{scheduleId}/activate")
    public ResponseEntity<Schedule> activateSchedule(@PathVariable int scheduleId) {
        return scheduleService.activateSchedule(scheduleId)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

        @DeleteMapping("/schedules/{scheduleId}")
        public ResponseEntity<Void> deleteSchedule(@PathVariable int scheduleId) {
            if (!scheduleService.deleteSchedule(scheduleId)) {
                return ResponseEntity.notFound().build();
            }
            return ResponseEntity.noContent().build();
        }
    }
