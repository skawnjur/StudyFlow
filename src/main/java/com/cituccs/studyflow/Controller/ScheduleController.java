package com.cituccs.studyflow.Controller;

import com.cituccs.studyflow.DTO.ScheduleRequest;
import com.cituccs.studyflow.Entity.Schedule;
import com.cituccs.studyflow.Security.OwnershipService;
import com.cituccs.studyflow.Security.SecurityUtils;
import com.cituccs.studyflow.Service.ScheduleService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class ScheduleController {

    private final ScheduleService scheduleService;
    private final OwnershipService ownershipService;

    public ScheduleController(ScheduleService scheduleService, OwnershipService ownershipService) {
        this.scheduleService = scheduleService;
        this.ownershipService = ownershipService;
    }

    @PostMapping("/users/{userId}/schedules")
    public ResponseEntity<?> createSchedule(@PathVariable int userId, @RequestBody ScheduleRequest request) {
        ownershipService.assertSameUser(SecurityUtils.requireCurrentUserId(), userId);
        try {
            Schedule schedule = request != null ? request.toEntity() : null;
            return scheduleService.createSchedule(userId, schedule)
                    .<ResponseEntity<?>>map(ResponseEntity::ok)
                    .orElseGet(() -> ResponseEntity.notFound().build());
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @GetMapping("/users/{userId}/schedules")
    public List<Schedule> getUserSchedules(@PathVariable int userId) {
        ownershipService.assertSameUser(SecurityUtils.requireCurrentUserId(), userId);
        return scheduleService.getUserSchedules(userId);
    }

    @PutMapping("/schedules/{scheduleId}/activate")
    public ResponseEntity<Schedule> activateSchedule(@PathVariable int scheduleId) {
        if (!ownershipService.verifyScheduleOwnedIfPresent(scheduleId, SecurityUtils.requireCurrentUserId())) {
            return ResponseEntity.notFound().build();
        }
        return scheduleService.activateSchedule(scheduleId)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/schedules/{scheduleId}")
    public ResponseEntity<Void> deleteSchedule(@PathVariable int scheduleId) {
        if (!ownershipService.verifyScheduleOwnedIfPresent(scheduleId, SecurityUtils.requireCurrentUserId())) {
            return ResponseEntity.notFound().build();
        }
        if (!scheduleService.deleteSchedule(scheduleId)) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.noContent().build();
    }
}
