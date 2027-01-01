package com.cituccs.studyflow.Service;

import com.cituccs.studyflow.DTO.TimeBlockRequest;
import com.cituccs.studyflow.Entity.SubmittedSchedule;
import com.cituccs.studyflow.Entity.TimeBlock;
import com.cituccs.studyflow.Repository.BlockNoteRepository;
import com.cituccs.studyflow.Repository.ScheduleRepository;
import com.cituccs.studyflow.Repository.SubmittedScheduleRepository;
import com.cituccs.studyflow.Repository.TimeBlockRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

@Service
public class SubmittedScheduleService {

    public static final int MAX_SCHEDULE_TEXT_LENGTH = 20_000;
    private static final int MAX_FILENAME_LENGTH = 120;
    private static final int MAX_CONFIRMED_BLOCKS = 100;
    private static final Set<String> VALID_DAYS = Set.of("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN");

    private final SubmittedScheduleRepository submittedScheduleRepository;
    private final ScheduleRepository scheduleRepository;
    private final TimeBlockRepository timeBlockRepository;
    private final BlockNoteRepository blockNoteRepository;
    private final ReminderService reminderService;
    private final GeminiOcrService geminiOcrService;
    private final ScheduleParserHelper scheduleParserHelper;
    private final TransactionTemplate transactionTemplate;

    public SubmittedScheduleService(SubmittedScheduleRepository submittedScheduleRepository,
                                    ScheduleRepository scheduleRepository,
                                    TimeBlockRepository timeBlockRepository,
                                    BlockNoteRepository blockNoteRepository,
                                    ReminderService reminderService,
                                    GeminiOcrService geminiOcrService,
                                    ScheduleParserHelper scheduleParserHelper,
                                    TransactionTemplate transactionTemplate) {
        this.submittedScheduleRepository = submittedScheduleRepository;
        this.scheduleRepository = scheduleRepository;
        this.timeBlockRepository = timeBlockRepository;
        this.blockNoteRepository = blockNoteRepository;
        this.reminderService = reminderService;
        this.geminiOcrService = geminiOcrService;
        this.scheduleParserHelper = scheduleParserHelper;
        this.transactionTemplate = transactionTemplate;
    }

    // UC-01: Process pasted text schedule via Gemini OCR & persist unverified TimeBlocks
    public Optional<SubmittedSchedule> submitSchedule(int scheduleId, SubmittedSchedule submission) {
        return submitSchedule(scheduleId, submission, true, false);
    }

    public Optional<SubmittedSchedule> submitSchedule(int scheduleId,
                                                      SubmittedSchedule submission,
                                                      boolean replaceExisting) {
        return submitSchedule(scheduleId, submission, replaceExisting, false);
    }

    public Optional<SubmittedSchedule> submitSchedule(int scheduleId,
                                                      SubmittedSchedule submission,
                                                      boolean replaceExisting,
                                                      boolean previewOnly) {
        if (!scheduleRepository.existsById(scheduleId)) {
            return Optional.empty();
        }

        String rawText = submission != null ? submission.getFilePathOrText() : null;
        if (rawText != null && rawText.length() > MAX_SCHEDULE_TEXT_LENGTH) {
            throw new IllegalArgumentException(
                    "Submitted schedule text exceeds the maximum length of " + MAX_SCHEDULE_TEXT_LENGTH + " characters."
            );
        }
        String format = (submission != null && submission.getInputFormat() != null && !submission.getInputFormat().isBlank())
                ? submission.getInputFormat().trim().toUpperCase(Locale.ENGLISH)
                : "TEXT";

        SubmittedSchedule saved = createInitialRecord(scheduleId, format, rawText);

        try {
            String rawAiJson = geminiOcrService.extractFromText(rawText);
            return Optional.of(saveParsedBlocksAndComplete(saved, rawAiJson, replaceExisting, previewOnly));
        } catch (IllegalStateException ex) {
            return Optional.of(markAsFailed(saved, ex.getMessage()));
        }
    }

    // UC-01: Process uploaded schedule image (PNG/JPG/WEBP), PDF, or TXT/CSV in memory
    public Optional<SubmittedSchedule> submitFileSchedule(int scheduleId, MultipartFile file) {
        return submitFileSchedule(scheduleId, file, true, false);
    }

    public Optional<SubmittedSchedule> submitFileSchedule(int scheduleId,
                                                          MultipartFile file,
                                                          boolean replaceExisting) {
        return submitFileSchedule(scheduleId, file, replaceExisting, false);
    }

    public Optional<SubmittedSchedule> submitFileSchedule(int scheduleId,
                                                          MultipartFile file,
                                                          boolean replaceExisting,
                                                          boolean previewOnly) {
        if (!scheduleRepository.existsById(scheduleId)) {
            return Optional.empty();
        }
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Uploaded file is empty. Please select an image or PDF.");
        }

        String filename = sanitizeFilename(file.getOriginalFilename());
        String mimeType = resolveSupportedMimeType(file.getContentType(), filename);
        String inputFormat = resolveInputFormat(mimeType);

        byte[] fileBytes;
        try {
            fileBytes = file.getBytes();
        } catch (IOException ex) {
            throw new IllegalArgumentException("Could not read uploaded file.", ex);
        }

        // Inspect actual file content / magic bytes so renamed or spoofed binaries are rejected before hitting Gemini.
        validateFileContent(fileBytes, mimeType);

        String decodedText = null;
        if ("text/plain".equals(mimeType) || "text/csv".equals(mimeType)) {
            decodedText = new String(fileBytes, StandardCharsets.UTF_8);
            if (decodedText.length() > MAX_SCHEDULE_TEXT_LENGTH) {
                throw new IllegalArgumentException(
                        "Uploaded text file exceeds the maximum length of " + MAX_SCHEDULE_TEXT_LENGTH + " characters."
                );
            }
        }

        String metadata = String.format("uploaded:%s (%s, %d bytes)", filename, mimeType, fileBytes.length);
        SubmittedSchedule saved = createInitialRecord(scheduleId, inputFormat, metadata);

        try {
            String rawAiJson = decodedText != null
                    ? geminiOcrService.extractFromText(decodedText)
                    : geminiOcrService.extractFromFile(fileBytes, mimeType);
            return Optional.of(saveParsedBlocksAndComplete(saved, rawAiJson, replaceExisting, previewOnly));
        } catch (IllegalStateException ex) {
            return Optional.of(markAsFailed(saved, ex.getMessage()));
        }
    }

    // UC-02: Atomically persist user-reviewed blocks after Step 2 verification.
    // Existing CLASS blocks are only replaced here (after explicit user confirmation), never during Step 1 preview.
    public Optional<List<TimeBlock>> confirmImportedBlocks(int scheduleId,
                                                           List<TimeBlockRequest> blockRequests,
                                                           boolean replaceExisting) {
        if (!scheduleRepository.existsById(scheduleId)) {
            return Optional.empty();
        }
        if (blockRequests == null || blockRequests.isEmpty()) {
            throw new IllegalArgumentException("At least one class block is required to confirm import.");
        }
        if (blockRequests.size() > MAX_CONFIRMED_BLOCKS) {
            throw new IllegalArgumentException("Cannot confirm more than " + MAX_CONFIRMED_BLOCKS + " blocks at once.");
        }

        List<TimeBlock> validatedBlocks = new ArrayList<>(blockRequests.size());
        for (TimeBlockRequest req : blockRequests) {
            if (req == null) {
                throw new IllegalArgumentException("Invalid null block entry in import confirmation.");
            }
            TimeBlock block = req.toEntity();
            String day = block.getDayOfWeek() != null ? block.getDayOfWeek().trim().toUpperCase(Locale.ENGLISH) : "";
            if (!VALID_DAYS.contains(day)) {
                throw new IllegalArgumentException("Invalid dayOfWeek in import confirmation: " + block.getDayOfWeek());
            }
            if (block.getStartTime() == null || block.getEndTime() == null) {
                throw new IllegalArgumentException("Start time and end time are required for every imported block.");
            }
            String normalizedType = (block.getBlockType() == null || block.getBlockType().isBlank())
                    ? "CLASS"
                    : block.getBlockType().trim().toUpperCase(Locale.ENGLISH);
            if ("CLASS".equals(normalizedType) && !block.getStartTime().isBefore(block.getEndTime())) {
                throw new IllegalArgumentException("Class end time must be after start time.");
            }
            if (!"CLASS".equals(normalizedType) && block.getStartTime().equals(block.getEndTime())) {
                throw new IllegalArgumentException("Block end time must differ from start time.");
            }

            block.setBlockID(0);
            block.setScheduleID(scheduleId);
            block.setDayOfWeek(day);
            block.setBlockType(normalizedType);
            block.setVerified(true);
            validatedBlocks.add(block);
        }

        List<TimeBlock> savedBlocks = transactionTemplate.execute(status -> {
            List<TimeBlock> blocksToSave;
            if (replaceExisting) {
                deleteExistingClassBlocks(scheduleId);
                blocksToSave = validatedBlocks;
            } else {
                blocksToSave = filterOutDuplicates(scheduleId, validatedBlocks);
            }

            List<TimeBlock> persistedBlocks = blocksToSave.isEmpty()
                    ? List.of()
                    : timeBlockRepository.saveAll(blocksToSave);

            if (!persistedBlocks.isEmpty()) {
                reminderService.createDefaultRemindersForBlocks(persistedBlocks);
            }
            return persistedBlocks;
        });

        return Optional.of(savedBlocks != null ? savedBlocks : List.of());
    }

    // Fetch all past schedule submissions for a given schedule, repopulating parsedBlocks from rawAiJson
    public List<SubmittedSchedule> getSubmissionsBySchedule(int scheduleId) {
        List<SubmittedSchedule> submissions = submittedScheduleRepository.findByScheduleID(scheduleId);
        for (SubmittedSchedule submission : submissions) {
            submission.setParsedBlocks(scheduleParserHelper.fromJson(submission.getRawAiJson()));
        }
        return submissions;
    }

    private SubmittedSchedule createInitialRecord(int scheduleId, String inputFormat, String filePathOrText) {
        SubmittedSchedule record = new SubmittedSchedule();
        record.setScheduleID(scheduleId);
        record.setInputFormat(inputFormat);
        record.setFilePathOrText(filePathOrText);
        record.setParsingStatus("PROCESSING");
        record.setErrorMessage(null);
        record.setSubmittedAt(LocalDateTime.now());
        return submittedScheduleRepository.save(record);
    }

    private SubmittedSchedule saveParsedBlocksAndComplete(SubmittedSchedule saved,
                                                          String rawAiJson,
                                                          boolean replaceExisting,
                                                          boolean previewOnly) {
        int scheduleId = saved.getScheduleID();
        List<TimeBlock> parsedBlocks = scheduleParserHelper.parseToTimeBlocks(rawAiJson, scheduleId);
        if (parsedBlocks.isEmpty()) {
            throw new IllegalStateException(
                    "No valid schedule classes were found. Please upload a clearer image/PDF or paste your schedule text."
            );
        }

        if (previewOnly) {
            for (TimeBlock block : parsedBlocks) {
                block.setVerified(false);
            }
            saved.setRawAiJson(scheduleParserHelper.toJson(parsedBlocks));
            saved.setParsingStatus("COMPLETED");
            saved.setErrorMessage(null);
            SubmittedSchedule completed = submittedScheduleRepository.save(saved);
            completed.setParsedBlocks(parsedBlocks);
            return completed;
        }

        // Only mutate existing TimeBlocks AFTER Gemini returns valid parsed blocks
        return transactionTemplate.execute(status -> {
            List<TimeBlock> blocksToSave;
            if (replaceExisting) {
                deleteExistingClassBlocks(scheduleId);
                blocksToSave = parsedBlocks;
            } else {
                blocksToSave = filterOutDuplicates(scheduleId, parsedBlocks);
            }

            // Keep verified = false on newly imported blocks for UC-02 Review & Verify
            for (TimeBlock block : blocksToSave) {
                block.setVerified(false);
            }

            List<TimeBlock> persistedBlocks = blocksToSave.isEmpty()
                    ? List.of()
                    : timeBlockRepository.saveAll(blocksToSave);

            if (!persistedBlocks.isEmpty()) {
                reminderService.createDefaultRemindersForBlocks(persistedBlocks);
            }

            saved.setRawAiJson(scheduleParserHelper.toJson(persistedBlocks));
            saved.setParsingStatus("COMPLETED");
            saved.setErrorMessage(null);

            SubmittedSchedule completed = submittedScheduleRepository.save(saved);
            completed.setParsedBlocks(persistedBlocks);
            return completed;
        });
    }

    // Safely delete only existing CLASS blocks (plus child notes & reminders); never delete manual STUDY or PERS blocks
    private void deleteExistingClassBlocks(int scheduleId) {
        List<TimeBlock> existingClassBlocks =
                timeBlockRepository.findByScheduleIDAndBlockTypeIgnoreCase(scheduleId, "CLASS");
        if (existingClassBlocks.isEmpty()) {
            return;
        }
        for (TimeBlock block : existingClassBlocks) {
            blockNoteRepository.deleteAll(blockNoteRepository.findByBlockID(block.getBlockID()));
            reminderService.deleteRemindersByBlockId(block.getBlockID());
        }
        timeBlockRepository.deleteAll(existingClassBlocks);
        timeBlockRepository.flush();
    }

    // Skip exact duplicates matching (dayOfWeek, startTime, endTime, courseCode) when appending
    private List<TimeBlock> filterOutDuplicates(int scheduleId, List<TimeBlock> parsedBlocks) {
        List<TimeBlock> existingBlocks = timeBlockRepository.findByScheduleID(scheduleId);
        Set<String> existingKeys = new HashSet<>();
        for (TimeBlock existing : existingBlocks) {
            existingKeys.add(buildDuplicateKey(existing));
        }

        List<TimeBlock> uniqueBlocks = new ArrayList<>();
        for (TimeBlock candidate : parsedBlocks) {
            if (existingKeys.add(buildDuplicateKey(candidate))) {
                uniqueBlocks.add(candidate);
            }
        }
        return uniqueBlocks;
    }

    private String buildDuplicateKey(TimeBlock block) {
        String day = block.getDayOfWeek() != null ? block.getDayOfWeek().trim().toUpperCase(Locale.ENGLISH) : "";
        String start = block.getStartTime() != null ? block.getStartTime().toString() : "";
        String end = block.getEndTime() != null ? block.getEndTime().toString() : "";
        String course = block.getCourseCode() != null ? block.getCourseCode().trim().toUpperCase(Locale.ENGLISH) : "";
        return day + "|" + start + "|" + end + "|" + course;
    }

    private SubmittedSchedule markAsFailed(SubmittedSchedule saved, String message) {
        saved.setParsingStatus("FAILED");
        saved.setErrorMessage(message);
        SubmittedSchedule failed = submittedScheduleRepository.save(saved);
        failed.setParsedBlocks(List.of());
        return failed;
    }

    private String resolveSupportedMimeType(String rawContentType, String filename) {
        String contentType = rawContentType != null ? rawContentType.trim().toLowerCase(Locale.ENGLISH) : "";
        String lowerName = filename.toLowerCase(Locale.ENGLISH);

        if ("image/png".equals(contentType) || lowerName.endsWith(".png")) {
            return "image/png";
        }
        if ("image/jpeg".equals(contentType) || "image/jpg".equals(contentType)
                || lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg")) {
            return "image/jpeg";
        }
        if ("image/webp".equals(contentType) || lowerName.endsWith(".webp")) {
            return "image/webp";
        }
        if ("application/pdf".equals(contentType) || lowerName.endsWith(".pdf")) {
            return "application/pdf";
        }
        if ("text/csv".equals(contentType) || "application/csv".equals(contentType) || lowerName.endsWith(".csv")) {
            return "text/csv";
        }
        if ("text/plain".equals(contentType) || lowerName.endsWith(".txt")) {
            return "text/plain";
        }

        throw new IllegalArgumentException(
                "Unsupported file type. Supported formats: PNG, JPG, WEBP, PDF, TXT, and CSV."
        );
    }

    private String resolveInputFormat(String mimeType) {
        if (mimeType.startsWith("image/")) return "IMAGE";
        if ("application/pdf".equals(mimeType)) return "PDF";
        if ("text/csv".equals(mimeType)) return "CSV";
        return "TXT";
    }

    static String sanitizeFilename(String rawName) {
        if (rawName == null || rawName.isBlank()) {
            return "upload";
        }
        // Strip path segments and control characters to keep stored metadata clean.
        String stripped = rawName.replace('\\', '/');
        int lastSlash = stripped.lastIndexOf('/');
        if (lastSlash >= 0) {
            stripped = stripped.substring(lastSlash + 1);
        }
        String cleaned = stripped.replaceAll("[\\p{Cntrl}]", "").trim();
        if (cleaned.isEmpty()) {
            return "upload";
        }
        return cleaned.length() > MAX_FILENAME_LENGTH ? cleaned.substring(0, MAX_FILENAME_LENGTH) : cleaned;
    }

    static void validateFileContent(byte[] bytes, String mimeType) {
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException("Uploaded file is empty. Please select an image or PDF.");
        }
        boolean valid = switch (mimeType) {
            case "image/png" -> hasPrefix(bytes, new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A});
            case "image/jpeg" -> hasPrefix(bytes, new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF});
            case "image/webp" -> bytes.length >= 12
                    && hasPrefix(bytes, new byte[]{'R', 'I', 'F', 'F'})
                    && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P';
            case "application/pdf" -> hasPrefix(bytes, new byte[]{'%', 'P', 'D', 'F', '-'});
            case "text/plain", "text/csv" -> !containsNullByte(bytes);
            default -> false;
        };
        if (!valid) {
            throw new IllegalArgumentException(
                    "Uploaded file content does not match the expected format (" + mimeType + ")."
            );
        }
    }

    private static boolean hasPrefix(byte[] bytes, byte[] prefix) {
        if (bytes.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if (bytes[i] != prefix[i]) {
                return false;
            }
        }
        return true;
    }

    private static boolean containsNullByte(byte[] bytes) {
        for (byte b : bytes) {
            if (b == 0x00) {
                return true;
            }
        }
        return false;
    }
}
