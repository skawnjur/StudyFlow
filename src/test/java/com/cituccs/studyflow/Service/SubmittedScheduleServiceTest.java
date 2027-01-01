package com.cituccs.studyflow.Service;

import com.cituccs.studyflow.DTO.TimeBlockRequest;
import com.cituccs.studyflow.Entity.SubmittedSchedule;
import com.cituccs.studyflow.Entity.TimeBlock;
import com.cituccs.studyflow.Repository.BlockNoteRepository;
import com.cituccs.studyflow.Repository.ScheduleRepository;
import com.cituccs.studyflow.Repository.SubmittedScheduleRepository;
import com.cituccs.studyflow.Repository.TimeBlockRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SubmittedScheduleServiceTest {

    @Mock
    private SubmittedScheduleRepository submittedScheduleRepository;
    @Mock
    private ScheduleRepository scheduleRepository;
    @Mock
    private TimeBlockRepository timeBlockRepository;
    @Mock
    private BlockNoteRepository blockNoteRepository;
    @Mock
    private ReminderService reminderService;
    @Mock
    private GeminiOcrService geminiOcrService;
    @Mock
    private TransactionTemplate transactionTemplate;

    private SubmittedScheduleService service;

    @BeforeEach
    void setUp() {
        ScheduleParserHelper parserHelper = new ScheduleParserHelper(new ObjectMapper());
        service = new SubmittedScheduleService(
                submittedScheduleRepository,
                scheduleRepository,
                timeBlockRepository,
                blockNoteRepository,
                reminderService,
                geminiOcrService,
                parserHelper,
                transactionTemplate
        );
    }

    @Test
    void submitSchedule_previewOnly_doesNotDeleteOrSaveTimeBlocks() {
        when(scheduleRepository.existsById(7)).thenReturn(true);
        when(submittedScheduleRepository.save(any(SubmittedSchedule.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(geminiOcrService.extractFromText(any()))
                .thenReturn("[{\"courseCode\":\"CS101\",\"title\":\"Intro CS\",\"dayOfWeek\":\"MON\",\"startTime\":\"09:00\",\"endTime\":\"10:30\",\"roomLocation\":\"NGE204\",\"blockType\":\"CLASS\"}]");

        SubmittedSchedule input = new SubmittedSchedule();
        input.setInputFormat("TEXT");
        input.setFilePathOrText("CS101 M 9:00-10:30");

        Optional<SubmittedSchedule> result = service.submitSchedule(7, input, true, true);

        assertTrue(result.isPresent());
        assertEquals("COMPLETED", result.get().getParsingStatus());
        assertEquals(1, result.get().getParsedBlocks().size());
        assertFalse(result.get().getParsedBlocks().get(0).isVerified());

        // Critical invariant: previewOnly never deletes existing CLASS blocks or persists TimeBlocks.
        verify(timeBlockRepository, never()).findByScheduleIDAndBlockTypeIgnoreCase(anyInt(), anyString());
        verify(timeBlockRepository, never()).deleteAll(anyList());
        verify(timeBlockRepository, never()).saveAll(anyList());
        verify(reminderService, never()).createDefaultRemindersForBlocks(anyList());
    }

    @Test
    void confirmImportedBlocks_replaceExisting_replacesClassBlocksAndMarksVerified() {
        when(scheduleRepository.existsById(7)).thenReturn(true);
        when(transactionTemplate.execute(any())).thenAnswer(inv -> {
            TransactionCallback<?> cb = inv.getArgument(0);
            return cb.doInTransaction(mock(TransactionStatus.class));
        });

        TimeBlock oldClass = new TimeBlock();
        oldClass.setBlockID(99);
        oldClass.setScheduleID(7);
        oldClass.setBlockType("CLASS");
        when(timeBlockRepository.findByScheduleIDAndBlockTypeIgnoreCase(7, "CLASS"))
                .thenReturn(List.of(oldClass));
        when(blockNoteRepository.findByBlockID(99)).thenReturn(List.of());
        when(timeBlockRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        TimeBlockRequest req = new TimeBlockRequest();
        req.setBlockType("CLASS");
        req.setCourseCode("CS101");
        req.setTitle("Intro CS");
        req.setDayOfWeek("mon");
        req.setStartTime(LocalTime.of(9, 0));
        req.setEndTime(LocalTime.of(10, 30));

        Optional<List<TimeBlock>> saved = service.confirmImportedBlocks(7, List.of(req), true);

        assertTrue(saved.isPresent());
        assertEquals(1, saved.get().size());
        TimeBlock persisted = saved.get().get(0);
        assertEquals(0, persisted.getBlockID());
        assertEquals(7, persisted.getScheduleID());
        assertEquals("MON", persisted.getDayOfWeek());
        assertTrue(persisted.isVerified());

        verify(reminderService).deleteRemindersByBlockId(99);
        verify(timeBlockRepository).deleteAll(List.of(oldClass));
        verify(reminderService).createDefaultRemindersForBlocks(saved.get());
    }

    @Test
    void confirmImportedBlocks_appendMode_preservesExistingClassesAndSkipsDuplicates() {
        when(scheduleRepository.existsById(7)).thenReturn(true);
        when(transactionTemplate.execute(any())).thenAnswer(inv -> {
            TransactionCallback<?> cb = inv.getArgument(0);
            return cb.doInTransaction(mock(TransactionStatus.class));
        });

        TimeBlock existing = new TimeBlock();
        existing.setBlockID(50);
        existing.setScheduleID(7);
        existing.setBlockType("CLASS");
        existing.setCourseCode("CS101");
        existing.setDayOfWeek("MON");
        existing.setStartTime(LocalTime.of(9, 0));
        existing.setEndTime(LocalTime.of(10, 30));
        when(timeBlockRepository.findByScheduleID(7)).thenReturn(List.of(existing));
        when(timeBlockRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        TimeBlockRequest duplicate = new TimeBlockRequest();
        duplicate.setBlockType("CLASS");
        duplicate.setCourseCode("CS101");
        duplicate.setTitle("Intro CS");
        duplicate.setDayOfWeek("MON");
        duplicate.setStartTime(LocalTime.of(9, 0));
        duplicate.setEndTime(LocalTime.of(10, 30));

        TimeBlockRequest fresh = new TimeBlockRequest();
        fresh.setBlockType("CLASS");
        fresh.setCourseCode("MATH101");
        fresh.setTitle("Calculus");
        fresh.setDayOfWeek("TUE");
        fresh.setStartTime(LocalTime.of(13, 0));
        fresh.setEndTime(LocalTime.of(14, 30));

        Optional<List<TimeBlock>> saved = service.confirmImportedBlocks(7, List.of(duplicate, fresh), false);

        assertTrue(saved.isPresent());
        assertEquals(1, saved.get().size());
        assertEquals("MATH101", saved.get().get(0).getCourseCode());

        verify(timeBlockRepository, never()).findByScheduleIDAndBlockTypeIgnoreCase(anyInt(), anyString());
        verify(timeBlockRepository, never()).deleteAll(anyList());
    }

    @Test
    void confirmImportedBlocks_invalidClassTimeRange_throwsIllegalArgument() {
        when(scheduleRepository.existsById(7)).thenReturn(true);

        TimeBlockRequest invalid = new TimeBlockRequest();
        invalid.setBlockType("CLASS");
        invalid.setDayOfWeek("MON");
        invalid.setStartTime(LocalTime.of(11, 0));
        invalid.setEndTime(LocalTime.of(9, 0));

        assertThrows(IllegalArgumentException.class,
                () -> service.confirmImportedBlocks(7, List.of(invalid), true));
        verify(transactionTemplate, never()).execute(any());
    }
}
