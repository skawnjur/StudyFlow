package com.cituccs.studyflow.Service;

import com.cituccs.studyflow.DTO.RecoverySlotDTO;
import com.cituccs.studyflow.Entity.TimeBlock;
import com.cituccs.studyflow.Repository.BlockNoteRepository;
import com.cituccs.studyflow.Repository.ScheduleRepository;
import com.cituccs.studyflow.Repository.TimeBlockRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TimeBlockServiceTest {

    @Mock
    private TimeBlockRepository timeBlockRepository;

    @Mock
    private BlockNoteRepository blockNoteRepository;

    @Mock
    private ReminderService reminderService;

    @Mock
    private ScheduleRepository scheduleRepository;

    private TimeBlockService timeBlockService;

    @BeforeEach
    void setUp() {
        timeBlockService = new TimeBlockService(
                timeBlockRepository, blockNoteRepository, reminderService, scheduleRepository);
    }

    private TimeBlock makeBlock(int id, int scheduleId, String type, String day, int startH, int startM, int endH, int endM) {
        TimeBlock b = new TimeBlock();
        b.setBlockID(id);
        b.setScheduleID(scheduleId);
        b.setBlockType(type);
        b.setDayOfWeek(day);
        b.setStartTime(LocalTime.of(startH, startM));
        b.setEndTime(LocalTime.of(endH, endM));
        return b;
    }

    @Test
    void findRecoverySlotsReturnsSlotsWhenOnlyTargetBlockExists() {
        TimeBlock target = makeBlock(1, 10, "STUDY", "MON", 9, 0, 11, 0);
        when(timeBlockRepository.findById(1)).thenReturn(Optional.of(target));
        when(timeBlockRepository.findByScheduleID(10)).thenReturn(List.of(target));

        List<RecoverySlotDTO> slots = timeBlockService.findRecoverySlots(1, "MON", LocalTime.of(8, 12));

        assertEquals(3, slots.size());
        // Spreads across 3 different days (1 earliest open slot per day).
        assertEquals("MON", slots.get(0).getDayOfWeek());
        assertEquals(LocalTime.of(8, 30), slots.get(0).getStartTime());
        assertEquals(LocalTime.of(10, 30), slots.get(0).getEndTime());

        assertEquals("TUE", slots.get(1).getDayOfWeek());
        assertEquals(LocalTime.of(7, 0), slots.get(1).getStartTime());
        assertEquals(LocalTime.of(9, 0), slots.get(1).getEndTime());

        assertEquals("WED", slots.get(2).getDayOfWeek());
        assertEquals(LocalTime.of(7, 0), slots.get(2).getStartTime());
        assertEquals(LocalTime.of(9, 0), slots.get(2).getEndTime());
    }

    @Test
    void findRecoverySlotsMergesOverlappingClassPersAndPersonalBlocks() {
        TimeBlock target = makeBlock(1, 10, "STUDY", "MON", 7, 0, 9, 0);
        TimeBlock cls = makeBlock(2, 10, "CLASS", "MON", 9, 0, 11, 0);
        TimeBlock pers = makeBlock(3, 10, "PERS", "MON", 10, 0, 12, 30);
        TimeBlock personal = makeBlock(4, 10, "PERSONAL", "MON", 12, 0, 14, 0);

        when(timeBlockRepository.findById(1)).thenReturn(Optional.of(target));
        when(timeBlockRepository.findByScheduleID(10)).thenReturn(List.of(target, cls, pers, personal));

        List<RecoverySlotDTO> slots = timeBlockService.findRecoverySlots(1, "MON", LocalTime.of(9, 0));

        assertEquals(3, slots.size());
        // Merged busy block covers [09:00, 14:00], so first open 2h slot is 14:00-16:00.
        assertEquals("MON", slots.get(0).getDayOfWeek());
        assertEquals(LocalTime.of(14, 0), slots.get(0).getStartTime());
        assertEquals(LocalTime.of(16, 0), slots.get(0).getEndTime());
    }

    @Test
    void findRecoverySlotsSkipsTightGapsTooShortForDuration() {
        TimeBlock target = makeBlock(1, 10, "STUDY", "TUE", 7, 0, 9, 0); // 2h duration
        TimeBlock morning = makeBlock(2, 10, "CLASS", "TUE", 7, 0, 10, 0);
        // Only a 90-minute gap (10:00-11:30) — too short for a 2h block!
        TimeBlock afternoon = makeBlock(3, 10, "CLASS", "TUE", 11, 30, 15, 0);

        when(timeBlockRepository.findById(1)).thenReturn(Optional.of(target));
        when(timeBlockRepository.findByScheduleID(10)).thenReturn(List.of(target, morning, afternoon));

        List<RecoverySlotDTO> slots = timeBlockService.findRecoverySlots(1, "TUE", LocalTime.of(7, 0));

        assertEquals(3, slots.size());
        assertEquals("TUE", slots.get(0).getDayOfWeek());
        assertEquals(LocalTime.of(15, 0), slots.get(0).getStartTime());
        assertEquals(LocalTime.of(17, 0), slots.get(0).getEndTime());
    }

    @Test
    void findRecoverySlotsWrapsFromSundayToMonday() {
        TimeBlock target = makeBlock(1, 10, "STUDY", "FRI", 9, 0, 11, 0);
        TimeBlock sunAllDay = makeBlock(2, 10, "CLASS", "SUN", 7, 0, 22, 0);

        when(timeBlockRepository.findById(1)).thenReturn(Optional.of(target));
        when(timeBlockRepository.findByScheduleID(10)).thenReturn(List.of(target, sunAllDay));

        List<RecoverySlotDTO> slots = timeBlockService.findRecoverySlots(1, "SUN", LocalTime.of(8, 0));

        assertEquals(3, slots.size());
        assertEquals("MON", slots.get(0).getDayOfWeek());
        assertEquals(LocalTime.of(7, 0), slots.get(0).getStartTime());
        assertEquals(LocalTime.of(9, 0), slots.get(0).getEndTime());
    }

    @Test
    void findRecoverySlotsSkipsTargetOwnCurrentSlot() {
        TimeBlock target = makeBlock(1, 10, "STUDY", "WED", 14, 0, 15, 0);
        when(timeBlockRepository.findById(1)).thenReturn(Optional.of(target));
        when(timeBlockRepository.findByScheduleID(10)).thenReturn(List.of(target));

        List<RecoverySlotDTO> slots = timeBlockService.findRecoverySlots(1, "WED", LocalTime.of(14, 0));

        assertEquals(3, slots.size());
        assertTrue(slots.stream().noneMatch(s ->
                "WED".equals(s.getDayOfWeek()) && LocalTime.of(14, 0).equals(s.getStartTime())));
        assertEquals(LocalTime.of(14, 30), slots.get(0).getStartTime());
    }

    @Test
    void findRecoverySlotsSameDayOnlyReturnsNonOverlappingSlots() {
        TimeBlock target = makeBlock(1, 10, "STUDY", "MON", 9, 0, 11, 0); // 2h duration
        TimeBlock thuClass = makeBlock(2, 10, "CLASS", "THU", 9, 0, 12, 0);

        when(timeBlockRepository.findById(1)).thenReturn(Optional.of(target));
        when(timeBlockRepository.findByScheduleID(10)).thenReturn(List.of(target, thuClass));

        List<RecoverySlotDTO> slots = timeBlockService.findRecoverySlots(1, "THU", LocalTime.of(7, 0), true);

        assertEquals(3, slots.size());
        assertTrue(slots.stream().allMatch(s -> "THU".equals(s.getDayOfWeek())));
        assertEquals(LocalTime.of(7, 0), slots.get(0).getStartTime());
        assertEquals(LocalTime.of(9, 0), slots.get(0).getEndTime());
        assertEquals(LocalTime.of(12, 0), slots.get(1).getStartTime());
        assertEquals(LocalTime.of(14, 0), slots.get(1).getEndTime());
        assertEquals(LocalTime.of(14, 0), slots.get(2).getStartTime());
        assertEquals(LocalTime.of(16, 0), slots.get(2).getEndTime());
    }

    @Test
    void findRecoverySlotsSupportsOvernightTargetBlock() {
        TimeBlock target = makeBlock(1, 10, "STUDY", "MON", 23, 0, 1, 0); // 2h overnight
        when(timeBlockRepository.findById(1)).thenReturn(Optional.of(target));
        when(timeBlockRepository.findByScheduleID(10)).thenReturn(List.of(target));

        List<RecoverySlotDTO> slots = timeBlockService.findRecoverySlots(1, "MON", LocalTime.of(7, 0));

        assertEquals(3, slots.size());
        assertEquals("MON", slots.get(0).getDayOfWeek());
        assertEquals(LocalTime.of(7, 0), slots.get(0).getStartTime());
        assertEquals(LocalTime.of(9, 0), slots.get(0).getEndTime());
    }

    @Test
    void findRecoverySlotsBlocksSameDayOvernightBusyBlock() {
        TimeBlock target = makeBlock(1, 10, "STUDY", "MON", 9, 0, 10, 0); // 1h
        TimeBlock daytime = makeBlock(2, 10, "CLASS", "MON", 7, 0, 19, 30);
        // Overnight block starting at 20:00 leaves only a 30m gap (19:30-20:00), too short for 1h.
        TimeBlock overnightBusy = makeBlock(3, 10, "PERSONAL", "MON", 20, 0, 1, 0);

        when(timeBlockRepository.findById(1)).thenReturn(Optional.of(target));
        when(timeBlockRepository.findByScheduleID(10)).thenReturn(List.of(target, daytime, overnightBusy));

        List<RecoverySlotDTO> slots = timeBlockService.findRecoverySlots(1, "MON", LocalTime.of(7, 0), true);

        assertTrue(slots.isEmpty());
    }

    @Test
    void findRecoverySlotsBlocksPreviousDayOvernightBusyBlock() {
        TimeBlock target = makeBlock(1, 10, "STUDY", "WED", 9, 0, 10, 0); // 1h
        TimeBlock sunOvernight = makeBlock(2, 10, "PERS", "SUN", 22, 0, 8, 30);

        when(timeBlockRepository.findById(1)).thenReturn(Optional.of(target));
        when(timeBlockRepository.findByScheduleID(10)).thenReturn(List.of(target, sunOvernight));

        List<RecoverySlotDTO> slots = timeBlockService.findRecoverySlots(1, "MON", LocalTime.of(7, 0), true);

        assertFalse(slots.isEmpty());
        assertEquals("MON", slots.get(0).getDayOfWeek());
        assertEquals(LocalTime.of(8, 30), slots.get(0).getStartTime());
        assertEquals(LocalTime.of(9, 30), slots.get(0).getEndTime());
    }

    @Test
    void findRecoverySlotsNeverEndsPastWakingEnd21() {
        TimeBlock target = makeBlock(1, 10, "STUDY", "FRI", 9, 0, 11, 0); // 2h
        TimeBlock busyUntil1930 = makeBlock(2, 10, "CLASS", "FRI", 7, 0, 19, 30);

        when(timeBlockRepository.findById(1)).thenReturn(Optional.of(target));
        when(timeBlockRepository.findByScheduleID(10)).thenReturn(List.of(target, busyUntil1930));

        // 19:30-21:00 is only 90m; previously WAKING_END=22:00 would have suggested 19:30-21:30.
        List<RecoverySlotDTO> slots = timeBlockService.findRecoverySlots(1, "FRI", LocalTime.of(7, 0), true);

        assertTrue(slots.isEmpty());

        // And with a busy block ending at 19:00, the only valid slot ends right at 21:00.
        TimeBlock busyUntil1900 = makeBlock(2, 10, "CLASS", "FRI", 7, 0, 19, 0);
        when(timeBlockRepository.findByScheduleID(10)).thenReturn(List.of(target, busyUntil1900));

        List<RecoverySlotDTO> fitSlots = timeBlockService.findRecoverySlots(1, "FRI", LocalTime.of(7, 0), true);

        assertEquals(1, fitSlots.size());
        assertEquals(LocalTime.of(19, 0), fitSlots.get(0).getStartTime());
        assertEquals(LocalTime.of(21, 0), fitSlots.get(0).getEndTime());
    }
}
