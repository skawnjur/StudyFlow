package com.cituccs.studyflow.Service;

import com.cituccs.studyflow.Controller.TimeBlockController;
import com.cituccs.studyflow.Entity.Reminder;
import com.cituccs.studyflow.Entity.Schedule;
import com.cituccs.studyflow.Entity.TimeBlock;
import com.cituccs.studyflow.Entity.User;
import com.cituccs.studyflow.Repository.BlockNoteRepository;
import com.cituccs.studyflow.Repository.ReminderRepository;
import com.cituccs.studyflow.Repository.ScheduleRepository;
import com.cituccs.studyflow.Repository.TimeBlockRepository;
import com.cituccs.studyflow.Security.AuthPrincipal;
import com.cituccs.studyflow.Security.GlobalExceptionHandler;
import com.cituccs.studyflow.Security.OwnershipService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class ReminderServiceTest {

    @Mock
    private ReminderRepository reminderRepository;

    @Mock
    private TimeBlockRepository timeBlockRepository;

    @Mock
    private BlockNoteRepository blockNoteRepository;

    @Mock
    private ScheduleRepository scheduleRepository;

    @Mock
    private TimeBlockService timeBlockService;

    private ReminderService reminderService;

    @BeforeEach
    void setUp() {
        reminderService = new ReminderService(reminderRepository, timeBlockRepository);
    }

    @Test
    void getRemindersByScheduleUsesSingleRepositoryQuery() {
        Reminder r1 = new Reminder();
        r1.setReminderID(1);
        r1.setBlockID(10);
        r1.setOffsetMinutes(15);

        when(reminderRepository.findByScheduleID(42)).thenReturn(List.of(r1));

        List<Reminder> result = reminderService.getRemindersBySchedule(42);
        assertEquals(1, result.size());
        assertEquals(1, result.get(0).getReminderID());
        verify(reminderRepository, times(1)).findByScheduleID(42);
    }

    @Test
    void updateReminderResetsTriggerFieldsWhenOffsetChanges() {
        Reminder existing = new Reminder();
        existing.setReminderID(5);
        existing.setBlockID(10);
        existing.setOffsetMinutes(15);
        existing.setSent(true);
        existing.setLastTriggeredForDate(LocalDate.of(2026, 6, 15));
        existing.setLastTriggeredAt(LocalDateTime.of(2026, 6, 15, 0, 45));

        Reminder updated = new Reminder();
        updated.setOffsetMinutes(30);

        when(reminderRepository.findById(5)).thenReturn(Optional.of(existing));
        when(reminderRepository.save(any(Reminder.class))).thenAnswer(inv -> inv.getArgument(0));

        Optional<Reminder> saved = reminderService.updateReminder(5, updated);

        assertTrue(saved.isPresent());
        assertEquals(30, saved.get().getOffsetMinutes());
        assertFalse(saved.get().isSent());
        assertNull(saved.get().getLastTriggeredForDate());
        assertNull(saved.get().getLastTriggeredAt());
    }

    @Test
    void updateReminderPreservesTriggerFieldsWhenOffsetUnchanged() {
        LocalDate triggeredDate = LocalDate.of(2026, 6, 15);
        LocalDateTime triggeredAt = LocalDateTime.of(2026, 6, 15, 0, 45);

        Reminder existing = new Reminder();
        existing.setReminderID(6);
        existing.setBlockID(10);
        existing.setOffsetMinutes(15);
        existing.setSent(true);
        existing.setLastTriggeredForDate(triggeredDate);
        existing.setLastTriggeredAt(triggeredAt);

        Reminder sameOffset = new Reminder();
        sameOffset.setOffsetMinutes(15);

        when(reminderRepository.findById(6)).thenReturn(Optional.of(existing));
        when(reminderRepository.save(any(Reminder.class))).thenAnswer(inv -> inv.getArgument(0));

        Optional<Reminder> saved = reminderService.updateReminder(6, sameOffset);

        assertTrue(saved.isPresent());
        assertTrue(saved.get().isSent());
        assertEquals(triggeredDate, saved.get().getLastTriggeredForDate());
        assertEquals(triggeredAt, saved.get().getLastTriggeredAt());
    }

    @Test
    void timeBlockControllerExposesScheduleRemindersEndpoint() throws Exception {
        User owner = new User();
        owner.setUserID(1);
        Schedule schedule = new Schedule();
        schedule.setScheduleID(3);
        schedule.setUser(owner);

        Reminder r = new Reminder();
        r.setReminderID(9);
        r.setBlockID(22);
        r.setOffsetMinutes(60);

        when(scheduleRepository.findById(3)).thenReturn(Optional.of(schedule));
        when(reminderRepository.findByScheduleID(3)).thenReturn(List.of(r));
        OwnershipService ownershipService = new OwnershipService(
                scheduleRepository, timeBlockRepository, blockNoteRepository, reminderRepository);
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(
                        new TimeBlockController(timeBlockService, reminderService, ownershipService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(new AuthPrincipal(1, "student@cit.edu"), null, List.of()));
        try {
            mockMvc.perform(get("/api/schedules/3/reminders"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].reminderID").value(9))
                    .andExpect(jsonPath("$[0].blockID").value(22))
                    .andExpect(jsonPath("$[0].offsetMinutes").value(60));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void createDefaultRemindersForBlocksSeedsEmptyAndFillsMissingStartEnd() {
        TimeBlock emptyBlock = new TimeBlock();
        emptyBlock.setBlockID(101);
        TimeBlock earlyOnlyBlock = new TimeBlock();
        earlyOnlyBlock.setBlockID(102);
        TimeBlock completeBlock = new TimeBlock();
        completeBlock.setBlockID(103);

        Reminder earlyReminder = new Reminder();
        earlyReminder.setReminderID(1);
        earlyReminder.setBlockID(102);
        earlyReminder.setOffsetMinutes(10);
        earlyReminder.setAnchor("START");

        Reminder existingStart = new Reminder();
        existingStart.setReminderID(2);
        existingStart.setBlockID(103);
        existingStart.setOffsetMinutes(0);
        existingStart.setAnchor("START");

        Reminder existingEnd = new Reminder();
        existingEnd.setReminderID(3);
        existingEnd.setBlockID(103);
        existingEnd.setOffsetMinutes(0);
        existingEnd.setAnchor("END");

        when(reminderRepository.findByBlockID(101)).thenReturn(List.of());
        when(reminderRepository.findByBlockID(102)).thenReturn(List.of(earlyReminder));
        when(reminderRepository.findByBlockID(103)).thenReturn(List.of(existingStart, existingEnd));

        int seeded = reminderService.createDefaultRemindersForBlocks(
                List.of(emptyBlock, earlyOnlyBlock, completeBlock));

        assertEquals(2, seeded);
        ArgumentCaptor<List<Reminder>> captor = ArgumentCaptor.forClass(List.class);
        verify(reminderRepository, times(1)).saveAll(captor.capture());
        List<Reminder> saved = captor.getValue();
        assertEquals(5, saved.size());

        List<Reminder> forEmpty = saved.stream().filter(r -> r.getBlockID() == 101).toList();
        assertEquals(3, forEmpty.size());
        assertEquals(5, forEmpty.get(0).getOffsetMinutes());
        assertEquals("START", forEmpty.get(0).getAnchor());
        assertEquals(0, forEmpty.get(1).getOffsetMinutes());
        assertEquals("START", forEmpty.get(1).getAnchor());
        assertEquals(0, forEmpty.get(2).getOffsetMinutes());
        assertEquals("END", forEmpty.get(2).getAnchor());

        List<Reminder> forEarlyOnly = saved.stream().filter(r -> r.getBlockID() == 102).toList();
        assertEquals(2, forEarlyOnly.size());
        assertEquals(0, forEarlyOnly.get(0).getOffsetMinutes());
        assertEquals("START", forEarlyOnly.get(0).getAnchor());
        assertEquals(0, forEarlyOnly.get(1).getOffsetMinutes());
        assertEquals("END", forEarlyOnly.get(1).getAnchor());

        assertTrue(saved.stream().noneMatch(r -> r.getBlockID() == 103));
        assertTrue(saved.stream().allMatch(r -> !r.isSent()));
    }

    @Test
    @SuppressWarnings("unchecked")
    void backfillDefaultRemindersForExistingBlocksSeedsMissingAndIsIdempotent() {
        TimeBlock completeBlock = new TimeBlock();
        completeBlock.setBlockID(1);
        TimeBlock oldBlockWithoutReminders = new TimeBlock();
        oldBlockWithoutReminders.setBlockID(2);
        TimeBlock earlyOnlyBlock = new TimeBlock();
        earlyOnlyBlock.setBlockID(3);

        Reminder completeStart = new Reminder();
        completeStart.setBlockID(1);
        completeStart.setOffsetMinutes(0);
        completeStart.setAnchor("START");

        Reminder completeEnd = new Reminder();
        completeEnd.setBlockID(1);
        completeEnd.setOffsetMinutes(0);
        completeEnd.setAnchor("END");

        Reminder earlyOnly = new Reminder();
        earlyOnly.setBlockID(3);
        earlyOnly.setOffsetMinutes(15);
        earlyOnly.setAnchor("START");

        when(timeBlockRepository.findAll()).thenReturn(List.of(completeBlock, oldBlockWithoutReminders, earlyOnlyBlock));
        when(reminderRepository.findAll()).thenReturn(List.of(completeStart, completeEnd, earlyOnly));

        int firstRun = reminderService.backfillDefaultRemindersForExistingBlocks();

        assertEquals(2, firstRun);
        ArgumentCaptor<List<Reminder>> captor = ArgumentCaptor.forClass(List.class);
        verify(reminderRepository, times(1)).saveAll(captor.capture());
        List<Reminder> saved = captor.getValue();
        assertEquals(5, saved.size());
        assertTrue(saved.stream().noneMatch(r -> r.getBlockID() == 1));
        assertEquals(3, saved.stream().filter(r -> r.getBlockID() == 2).count());
        assertEquals(2, saved.stream().filter(r -> r.getBlockID() == 3).count());

        // Second run: every block now has both (0, START) and (0, END), so nothing is inserted
        clearInvocations(reminderRepository);
        List<Reminder> allNow = new java.util.ArrayList<>(List.of(completeStart, completeEnd, earlyOnly));
        allNow.addAll(saved);
        when(reminderRepository.findAll()).thenReturn(allNow);

        int secondRun = reminderService.backfillDefaultRemindersForExistingBlocks();

        assertEquals(0, secondRun);
        verify(reminderRepository, never()).saveAll(any());
    }

    @Test
    void addReminderReturnsExistingInsteadOfCreatingDuplicate() {
        Reminder existing = new Reminder();
        existing.setReminderID(77);
        existing.setBlockID(10);
        existing.setOffsetMinutes(0);
        existing.setAnchor("END");

        Reminder duplicate = new Reminder();
        duplicate.setOffsetMinutes(0);
        duplicate.setAnchor("end");

        when(timeBlockRepository.existsById(10)).thenReturn(true);
        when(reminderRepository.findByBlockID(10)).thenReturn(List.of(existing));

        Optional<Reminder> result = reminderService.addReminder(10, duplicate);

        assertTrue(result.isPresent());
        assertEquals(77, result.get().getReminderID());
        verify(reminderRepository, never()).save(any(Reminder.class));
    }

    @Test
    void createBlockAutomaticallySeedsDefaultReminders() {
        ReminderService spyReminderService = spy(reminderService);
        TimeBlockService service = new TimeBlockService(
                timeBlockRepository, blockNoteRepository, spyReminderService, scheduleRepository);

        TimeBlock newBlock = new TimeBlock();
        newBlock.setScheduleID(5);
        newBlock.setBlockType("CLASS");
        newBlock.setTitle("Software Engineering");
        newBlock.setDayOfWeek("MON");
        newBlock.setStartTime(LocalTime.of(9, 0));
        newBlock.setEndTime(LocalTime.of(10, 30));

        when(scheduleRepository.existsById(5)).thenReturn(true);
        when(timeBlockRepository.save(any(TimeBlock.class))).thenAnswer(inv -> {
            TimeBlock b = inv.getArgument(0);
            b.setBlockID(55);
            return b;
        });
        when(reminderRepository.findByBlockID(55)).thenReturn(List.of());

        Optional<TimeBlock> created = service.createBlock(newBlock);

        assertTrue(created.isPresent());
        assertEquals(55, created.get().getBlockID());
        verify(spyReminderService, times(1)).createDefaultRemindersForBlocks(List.of(created.get()));
        verify(reminderRepository, times(1)).saveAll(anyList());
    }

    @Test
    void updateReminderPreservesEndAnchorWhenAnchorIsOmitted() {
        Reminder existing = new Reminder();
        existing.setReminderID(88);
        existing.setBlockID(10);
        existing.setOffsetMinutes(10);
        existing.setAnchor("END");
        existing.setSent(true);
        existing.setLastTriggeredForDate(LocalDate.of(2026, 6, 15));

        Reminder offsetOnly = new Reminder();
        offsetOnly.setOffsetMinutes(15);

        when(reminderRepository.findById(88)).thenReturn(Optional.of(existing));
        when(reminderRepository.save(any(Reminder.class))).thenAnswer(inv -> inv.getArgument(0));

        Optional<Reminder> saved = reminderService.updateReminder(88, offsetOnly);

        assertTrue(saved.isPresent());
        assertEquals(15, saved.get().getOffsetMinutes());
        assertEquals("END", saved.get().getAnchor());
        assertFalse(saved.get().isSent());
        assertNull(saved.get().getLastTriggeredForDate());
    }

    @Test
    void addReminderRecoversFromConcurrentDuplicateConstraintViolation() {
        Reminder winner = new Reminder();
        winner.setReminderID(91);
        winner.setBlockID(10);
        winner.setOffsetMinutes(5);
        winner.setAnchor("START");

        Reminder concurrent = new Reminder();
        concurrent.setOffsetMinutes(5);
        concurrent.setAnchor("START");

        when(timeBlockRepository.existsById(10)).thenReturn(true);
        when(reminderRepository.findByBlockID(10))
                .thenReturn(List.of())
                .thenReturn(List.of(winner));
        when(reminderRepository.save(any(Reminder.class)))
                .thenThrow(new DataIntegrityViolationException("uk_reminder_block_offset_anchor"));

        Optional<Reminder> result = reminderService.addReminder(10, concurrent);

        assertTrue(result.isPresent());
        assertEquals(91, result.get().getReminderID());
    }
}
