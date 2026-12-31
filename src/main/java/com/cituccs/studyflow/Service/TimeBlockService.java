package com.cituccs.studyflow.Service;

import com.cituccs.studyflow.DTO.RecoverySlotDTO;
import com.cituccs.studyflow.Entity.BlockNote;
import com.cituccs.studyflow.Entity.TimeBlock;
import com.cituccs.studyflow.Repository.BlockNoteRepository;
import com.cituccs.studyflow.Repository.ScheduleRepository;
import com.cituccs.studyflow.Repository.TimeBlockRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

@Service
public class TimeBlockService {

    private static final Set<String> VALID_PRIORITIES = Set.of("HIGH", "MED", "LOW", "NONE");
    private static final Pattern HEX_COLOR_PATTERN = Pattern.compile("^#[0-9A-Fa-f]{6}$");
    private static final List<String> DAYS_ORDER = List.of("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN");
    private static final LocalTime WAKING_START = LocalTime.of(7, 0);
    private static final LocalTime WAKING_END = LocalTime.of(21, 0);
    private static final int MINUTES_PER_DAY = 24 * 60;
    private static final int STEP_MINUTES = 30;
    private static final int MAX_RECOVERY_SLOTS = 3;

    private final TimeBlockRepository timeBlockRepository;
    private final BlockNoteRepository blockNoteRepository;
    private final ReminderService reminderService;
    private final ScheduleRepository scheduleRepository;

    public TimeBlockService(TimeBlockRepository timeBlockRepository,
                            BlockNoteRepository blockNoteRepository,
                            ReminderService reminderService,
                            ScheduleRepository scheduleRepository) {
        this.timeBlockRepository = timeBlockRepository;
        this.blockNoteRepository = blockNoteRepository;
        this.reminderService = reminderService;
        this.scheduleRepository = scheduleRepository;
    }

    // --- TIME BLOCKS (UC-02 & UC-03) ---

    public List<TimeBlock> getBlocksBySchedule(int scheduleId) {
        return timeBlockRepository.findByScheduleID(scheduleId);
    }

    // Validates scheduleID & time range; returns empty Optional if schedule does not exist
    public Optional<TimeBlock> createBlock(TimeBlock block) {
        if (block == null || block.getScheduleID() <= 0) {
            throw new IllegalArgumentException("A valid scheduleID is required.");
        }
        validateTimeRange(block.getStartTime(), block.getEndTime(), block.getBlockType());
        validateColorHex(block.getColorHex());
        if (block.getDayOfWeek() != null && !block.getDayOfWeek().isBlank()) {
            block.setDayOfWeek(normalizeDayOfWeek(block.getDayOfWeek()));
        }
        if (!scheduleRepository.existsById(block.getScheduleID())) {
            return Optional.empty();
        }

        // Always insert a new row — never allow caller-supplied blockID to overwrite another block via JPA merge.
        block.setBlockID(0);
        block.setPriorityLevel(normalizePriorityLevel(block.getPriorityLevel()));
        TimeBlock saved = timeBlockRepository.save(block);
        reminderService.createDefaultRemindersForBlocks(List.of(saved));
        return Optional.of(saved);
    }

    public Optional<TimeBlock> updateBlock(int blockId, TimeBlock updated) {
        return timeBlockRepository.findById(blockId).map(existing -> {
            String effectiveType = updated.getBlockType() != null ? updated.getBlockType() : existing.getBlockType();
            LocalTime effectiveStart = updated.getStartTime() != null ? updated.getStartTime() : existing.getStartTime();
            LocalTime effectiveEnd = updated.getEndTime() != null ? updated.getEndTime() : existing.getEndTime();
            validateTimeRange(effectiveStart, effectiveEnd, effectiveType);
            validateColorHex(updated.getColorHex());
            String normalizedDay = updated.getDayOfWeek() != null ? normalizeDayOfWeek(updated.getDayOfWeek()) : null;

            boolean scheduleTimingChanged =
                    (normalizedDay != null && !normalizedDay.equals(existing.getDayOfWeek()))
                    || (updated.getStartTime() != null && !updated.getStartTime().equals(existing.getStartTime()))
                    || (updated.getEndTime() != null && !updated.getEndTime().equals(existing.getEndTime()));

            if (updated.getBlockType() != null) existing.setBlockType(updated.getBlockType());
            if (updated.getCourseCode() != null) existing.setCourseCode(updated.getCourseCode());
            if (updated.getTitle() != null) existing.setTitle(updated.getTitle());
            if (normalizedDay != null) existing.setDayOfWeek(normalizedDay);
            if (updated.getStartTime() != null) existing.setStartTime(updated.getStartTime());
            if (updated.getEndTime() != null) existing.setEndTime(updated.getEndTime());
            if (updated.getRoomLocation() != null) existing.setRoomLocation(updated.getRoomLocation());
            if (updated.getPriorityLevel() != null) {
                existing.setPriorityLevel(normalizePriorityLevel(updated.getPriorityLevel()));
            }
            if (updated.getColorHex() != null) existing.setColorHex(updated.getColorHex());
            // Preserve existing.isVerified() so normal edits never silently un-verify a block; use /verify instead
            TimeBlock saved = timeBlockRepository.save(existing);
            if (scheduleTimingChanged) {
                reminderService.resetTriggersForBlock(blockId);
            }
            return saved;
        });
    }

    public Optional<TimeBlock> verifyBlock(int blockId) {
        return timeBlockRepository.findById(blockId).map(block -> {
            block.setVerified(true);
            return timeBlockRepository.save(block);
        });
    }

    // Cascade-deletes child notes and reminders atomically before deleting the block
    @Transactional
    public boolean deleteBlock(int blockId) {
        if (!timeBlockRepository.existsById(blockId)) {
            return false;
        }
        blockNoteRepository.deleteAll(blockNoteRepository.findByBlockID(blockId));
        reminderService.deleteRemindersByBlockId(blockId);
        timeBlockRepository.deleteById(blockId);
        return true;
    }

    private static final int MAX_OVERNIGHT_SECONDS = 12 * 60 * 60;

    private void validateTimeRange(LocalTime startTime, LocalTime endTime, String blockType) {
        if (startTime == null || endTime == null) {
            throw new IllegalArgumentException("Both startTime and endTime are required.");
        }
        if (startTime.equals(endTime)) {
            throw new IllegalArgumentException("endTime must be different from startTime.");
        }
        if ("CLASS".equalsIgnoreCase(blockType) && !startTime.isBefore(endTime)) {
            throw new IllegalArgumentException("endTime must be after startTime.");
        }
        if (endTime.isBefore(startTime)) {
            int overnightSeconds = endTime.toSecondOfDay() + 24 * 60 * 60 - startTime.toSecondOfDay();
            if (overnightSeconds > MAX_OVERNIGHT_SECONDS) {
                throw new IllegalArgumentException("Overnight blocks cannot exceed 12 hours.");
            }
        }
    }

    private void validateColorHex(String colorHex) {
        if (colorHex != null && !colorHex.isBlank() && !HEX_COLOR_PATTERN.matcher(colorHex.trim()).matches()) {
            throw new IllegalArgumentException("colorHex must be a valid 6-digit hex color (e.g. #4F46E5).");
        }
    }

    private String normalizeDayOfWeek(String raw) {
        String upper = raw.trim().toUpperCase(Locale.ENGLISH);
        if (!DAYS_ORDER.contains(upper)) {
            throw new IllegalArgumentException("dayOfWeek must be one of: MON, TUE, WED, THU, FRI, SAT, SUN.");
        }
        return upper;
    }

    private String normalizePriorityLevel(String raw) {
        if (raw == null || raw.isBlank()) {
            return "NONE";
        }
        String upper = raw.trim().toUpperCase(Locale.ENGLISH);
        if ("MEDIUM".equals(upper)) {
            return "MED";
        }
        if (VALID_PRIORITIES.contains(upper)) {
            return upper;
        }
        throw new IllegalArgumentException("priorityLevel must be one of: HIGH, MED, LOW, NONE.");
    }

    // --- RECOVERY SLOTS (Phase 3: "Missed Block" Auto-Recovery) ---

    public List<RecoverySlotDTO> findRecoverySlots(int blockId, String fromDay, LocalTime fromTime) {
        return findRecoverySlots(blockId, fromDay, fromTime, false);
    }

    public List<RecoverySlotDTO> findRecoverySlots(int blockId, String fromDay, LocalTime fromTime, boolean sameDayOnly) {
        TimeBlock target = timeBlockRepository.findById(blockId)
                .orElseThrow(() -> new IllegalArgumentException("Block not found."));

        if (target.getStartTime() == null || target.getEndTime() == null) {
            throw new IllegalArgumentException("Target block must have both startTime and endTime.");
        }

        int targetStartMin = toMinutes(target.getStartTime());
        int targetEndMin = toMinutes(target.getEndTime());
        if (targetStartMin == targetEndMin) {
            throw new IllegalArgumentException("Target block must have a positive duration.");
        }
        int durationMin = targetEndMin <= targetStartMin
                ? targetEndMin + MINUTES_PER_DAY - targetStartMin
                : targetEndMin - targetStartMin;

        String normalizedDay = fromDay == null ? "" : fromDay.trim().toUpperCase(Locale.ENGLISH);
        int startDayIndex = DAYS_ORDER.indexOf(normalizedDay);
        if (startDayIndex == -1) {
            throw new IllegalArgumentException("fromDay must be one of: MON, TUE, WED, THU, FRI, SAT, SUN.");
        }

        LocalTime startCursor = fromTime != null ? fromTime : WAKING_START;

        // All OTHER blocks in the same schedule (covers CLASS, STUDY, PERS, and PERSONAL).
        List<TimeBlock> otherBlocks = timeBlockRepository.findByScheduleID(target.getScheduleID()).stream()
                .filter(b -> b.getBlockID() != blockId)
                .toList();

        List<RecoverySlotDTO> suggestions = new ArrayList<>();
        int maxDaysToScan = sameDayOnly ? 1 : DAYS_ORDER.size();
        int wakingStartMin = toMinutes(WAKING_START);
        int wakingEndMin = toMinutes(WAKING_END);

        for (int offsets = 0; offsets < maxDaysToScan && suggestions.size() < MAX_RECOVERY_SLOTS; offsets++) {
            int dayIndex = (startDayIndex + offsets) % DAYS_ORDER.size();
            String day = DAYS_ORDER.get(dayIndex);
            String prevDay = DAYS_ORDER.get((startDayIndex + offsets - 1 + DAYS_ORDER.size()) % DAYS_ORDER.size());

            List<int[]> busy = new ArrayList<>();
            for (TimeBlock b : otherBlocks) {
                if (b.getStartTime() == null || b.getEndTime() == null) {
                    continue;
                }
                int bStart = toMinutes(b.getStartTime());
                int bEnd = toMinutes(b.getEndTime());
                if (bStart == bEnd) {
                    continue;
                }
                boolean isOvernight = bEnd < bStart;
                if (day.equalsIgnoreCase(b.getDayOfWeek())) {
                    busy.add(new int[]{bStart, isOvernight ? MINUTES_PER_DAY : bEnd});
                } else if (isOvernight && prevDay.equalsIgnoreCase(b.getDayOfWeek()) && bEnd > 0) {
                    busy.add(new int[]{0, bEnd});
                }
            }

            List<int[]> mergedBusy = mergeIntervals(busy);

            int candidateStartMin;
            if (offsets == 0) {
                int cursorMin = toMinutes(startCursor);
                int roundMin = ((cursorMin + STEP_MINUTES - 1) / STEP_MINUTES) * STEP_MINUTES;
                candidateStartMin = Math.max(wakingStartMin, roundMin);
            } else {
                candidateStartMin = wakingStartMin;
            }

            while (candidateStartMin + durationMin <= wakingEndMin && suggestions.size() < MAX_RECOVERY_SLOTS) {
                int candidateEndMin = candidateStartMin + durationMin;
                LocalTime candidateStart = LocalTime.of(candidateStartMin / 60, candidateStartMin % 60);
                LocalTime candidateEnd = LocalTime.of(candidateEndMin / 60, candidateEndMin % 60);

                boolean isSameAsCurrentSlot = day.equalsIgnoreCase(target.getDayOfWeek())
                        && candidateStart.equals(target.getStartTime());

                boolean hasConflict = false;
                for (int[] busySlot : mergedBusy) {
                    if (candidateStartMin < busySlot[1] && candidateEndMin > busySlot[0]) {
                        hasConflict = true;
                        break;
                    }
                }
                if (!isSameAsCurrentSlot && !hasConflict) {
                    suggestions.add(new RecoverySlotDTO(day, candidateStart, candidateEnd));
                    if (!sameDayOnly) {
                        // Spread "Any day" suggestions across different days (1 earliest slot per day).
                        break;
                    }
                    // When browsing one specific day, advance past this slot so suggestions never overlap.
                    candidateStartMin += durationMin;
                    continue;
                }
                candidateStartMin += STEP_MINUTES;
            }
        }

        return suggestions;
    }

    private static int toMinutes(LocalTime time) {
        return time.getHour() * 60 + time.getMinute();
    }

    // Helper for step 2: merge overlapping/touching [start, end] minute-of-day intervals (sorted by start).
    private List<int[]> mergeIntervals(List<int[]> intervals) {
        if (intervals.isEmpty()) {
            return List.of();
        }
        intervals.sort(Comparator.comparingInt(a -> a[0]));
        List<int[]> merged = new ArrayList<>();
        int[] first = intervals.get(0);
        merged.add(new int[]{first[0], first[1]});

        for (int i = 1; i < intervals.size(); i++) {
            int[] current = intervals.get(i);
            int[] last = merged.get(merged.size() - 1);

            if (current[0] <= last[1]) {
                if (current[1] > last[1]) {
                    last[1] = current[1];
                }
            } else {
                merged.add(new int[]{current[0], current[1]});
            }
        }
        return merged;
    }

    // --- BLOCK NOTES (UC-04) ---

    public List<BlockNote> getNotesByBlock(int blockId) {
        return blockNoteRepository.findByBlockID(blockId);
    }

    public Optional<BlockNote> addNote(int blockId, BlockNote note) {
        if (!timeBlockRepository.existsById(blockId)) {
            return Optional.empty();
        }
        BlockNote fresh = new BlockNote();
        fresh.setBlockID(blockId);
        fresh.setContent(note != null ? note.getContent() : null);
        fresh.setCompleted(note != null && note.isCompleted());
        return Optional.of(blockNoteRepository.save(fresh));
    }

    public Optional<BlockNote> toggleNote(int noteId) {
        return blockNoteRepository.findById(noteId).map(note -> {
            note.setCompleted(!note.isCompleted());
            return blockNoteRepository.save(note);
        });
    }

    public boolean deleteNote(int noteId) {
        if (!blockNoteRepository.existsById(noteId)) {
            return false;
        }
        blockNoteRepository.deleteById(noteId);
        return true;
    }
}