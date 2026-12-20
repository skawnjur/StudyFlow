package com.cituccs.studyflow.Service;

import com.cituccs.studyflow.Controller.TimeBlockController;
import com.cituccs.studyflow.Entity.Reminder;
import com.cituccs.studyflow.Entity.TimeBlock;
import com.cituccs.studyflow.Repository.ReminderRepository;
import com.cituccs.studyflow.Repository.TimeBlockRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDate;
import java.time.LocalDateTime;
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
        Reminder r = new Reminder();
        r.setReminderID(9);
        r.setBlockID(22);
        r.setOffsetMinutes(60);

        when(reminderRepository.findByScheduleID(3)).thenReturn(List.of(r));
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new TimeBlockController(timeBlockService, reminderService)).build();

        mockMvc.perform(get("/api/schedules/3/reminders"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].reminderID").value(9))
                .andExpect(jsonPath("$[0].blockID").value(22))
                .andExpect(jsonPath("$[0].offsetMinutes").value(60));
    }

    @Test
    @SuppressWarnings("unchecked")
    void createDefaultRemindersForBlocksSeedsOnlyBlocksWithoutReminders() {
        TimeBlock emptyBlock = new TimeBlock();
        emptyBlock.setBlockID(101);
        TimeBlock existingBlock = new TimeBlock();
        existingBlock.setBlockID(102);

        Reminder existingReminder = new Reminder();
        existingReminder.setReminderID(1);
        existingReminder.setBlockID(102);
        existingReminder.setOffsetMinutes(10);

        when(reminderRepository.findByBlockID(101)).thenReturn(List.of());
        when(reminderRepository.findByBlockID(102)).thenReturn(List.of(existingReminder));

        int seeded = reminderService.createDefaultRemindersForBlocks(List.of(emptyBlock, existingBlock));

        assertEquals(1, seeded);
        ArgumentCaptor<List<Reminder>> captor = ArgumentCaptor.forClass(List.class);
        verify(reminderRepository, times(1)).saveAll(captor.capture());
        List<Reminder> saved = captor.getValue();
        assertEquals(3, saved.size());
        assertTrue(saved.stream().allMatch(r -> r.getBlockID() == 101 && !r.isSent()));
        assertEquals(5, saved.get(0).getOffsetMinutes());
        assertEquals("START", saved.get(0).getAnchor());
        assertEquals(0, saved.get(1).getOffsetMinutes());
        assertEquals("START", saved.get(1).getAnchor());
        assertEquals(0, saved.get(2).getOffsetMinutes());
        assertEquals("END", saved.get(2).getAnchor());
    }

    @Test
    @SuppressWarnings("unchecked")
    void backfillDefaultRemindersForExistingBlocksSeedsMissingAndIsIdempotent() {
        TimeBlock blockWithReminders = new TimeBlock();
        blockWithReminders.setBlockID(1);
        TimeBlock oldBlockWithoutReminders = new TimeBlock();
        oldBlockWithoutReminders.setBlockID(2);

        when(timeBlockRepository.findAll()).thenReturn(List.of(blockWithReminders, oldBlockWithoutReminders));
        when(reminderRepository.findDistinctBlockIdsWithReminders()).thenReturn(List.of(1));

        int firstRun = reminderService.backfillDefaultRemindersForExistingBlocks();

        assertEquals(1, firstRun);
        ArgumentCaptor<List<Reminder>> captor = ArgumentCaptor.forClass(List.class);
        verify(reminderRepository, times(1)).saveAll(captor.capture());
        List<Reminder> saved = captor.getValue();
        assertEquals(3, saved.size());
        assertTrue(saved.stream().allMatch(r -> r.getBlockID() == 2));

        // Second run: every block now has reminders, so nothing is inserted
        clearInvocations(reminderRepository);
        when(reminderRepository.findDistinctBlockIdsWithReminders()).thenReturn(List.of(1, 2));

        int secondRun = reminderService.backfillDefaultRemindersForExistingBlocks();

        assertEquals(0, secondRun);
        verify(reminderRepository, never()).saveAll(any());
    }
}
