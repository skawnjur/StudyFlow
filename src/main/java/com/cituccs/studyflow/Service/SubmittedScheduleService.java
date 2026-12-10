package com.cituccs.studyflow.Service;

import com.cituccs.studyflow.Entity.SubmittedSchedule;
import com.cituccs.studyflow.Entity.TimeBlock;
import com.cituccs.studyflow.Repository.ScheduleRepository;
import com.cituccs.studyflow.Repository.SubmittedScheduleRepository;
import com.cituccs.studyflow.Repository.TimeBlockRepository;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Service
public class SubmittedScheduleService {

    private final SubmittedScheduleRepository submittedScheduleRepository;
    private final ScheduleRepository scheduleRepository;
    private final TimeBlockRepository timeBlockRepository;
    private final GeminiOcrService geminiOcrService;
    private final ScheduleParserHelper scheduleParserHelper;

    public SubmittedScheduleService(SubmittedScheduleRepository submittedScheduleRepository,
                                    ScheduleRepository scheduleRepository,
                                    TimeBlockRepository timeBlockRepository,
                                    GeminiOcrService geminiOcrService,
                                    ScheduleParserHelper scheduleParserHelper) {
        this.submittedScheduleRepository = submittedScheduleRepository;
        this.scheduleRepository = scheduleRepository;
        this.timeBlockRepository = timeBlockRepository;
        this.geminiOcrService = geminiOcrService;
        this.scheduleParserHelper = scheduleParserHelper;
    }

    // UC-01: Process pasted text schedule via Gemini OCR & persist unverified TimeBlocks
    public Optional<SubmittedSchedule> submitSchedule(int scheduleId, SubmittedSchedule submission) {
        if (!scheduleRepository.existsById(scheduleId)) {
            return Optional.empty();
        }

        String rawText = submission != null ? submission.getFilePathOrText() : null;
        String format = (submission != null && submission.getInputFormat() != null && !submission.getInputFormat().isBlank())
                ? submission.getInputFormat().trim().toUpperCase(Locale.ENGLISH)
                : "TEXT";

        SubmittedSchedule saved = createInitialRecord(scheduleId, format, rawText);

        try {
            String rawAiJson = geminiOcrService.extractFromText(rawText);
            return Optional.of(saveParsedBlocksAndComplete(saved, rawAiJson));
        } catch (IllegalStateException ex) {
            return Optional.of(markAsFailed(saved, ex.getMessage()));
        }
    }

    // UC-01: Process uploaded schedule image (PNG/JPG/WEBP), PDF, or TXT/CSV in memory
    public Optional<SubmittedSchedule> submitFileSchedule(int scheduleId, MultipartFile file) {
        if (!scheduleRepository.existsById(scheduleId)) {
            return Optional.empty();
        }
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Uploaded file is empty. Please select an image or PDF.");
        }

        String filename = (file.getOriginalFilename() != null && !file.getOriginalFilename().isBlank())
                ? file.getOriginalFilename().trim()
                : "upload";
        String mimeType = resolveSupportedMimeType(file.getContentType(), filename);
        String inputFormat = resolveInputFormat(mimeType);

        byte[] fileBytes;
        try {
            fileBytes = file.getBytes();
        } catch (IOException ex) {
            throw new IllegalArgumentException("Could not read uploaded file.", ex);
        }

        String metadata = String.format("uploaded:%s (%s, %d bytes)", filename, mimeType, fileBytes.length);
        SubmittedSchedule saved = createInitialRecord(scheduleId, inputFormat, metadata);

        try {
            String rawAiJson;
            if ("text/plain".equals(mimeType) || "text/csv".equals(mimeType)) {
                rawAiJson = geminiOcrService.extractFromText(new String(fileBytes, StandardCharsets.UTF_8));
            } else {
                rawAiJson = geminiOcrService.extractFromFile(fileBytes, mimeType);
            }
            return Optional.of(saveParsedBlocksAndComplete(saved, rawAiJson));
        } catch (IllegalStateException ex) {
            return Optional.of(markAsFailed(saved, ex.getMessage()));
        }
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

    private SubmittedSchedule saveParsedBlocksAndComplete(SubmittedSchedule saved, String rawAiJson) {
        List<TimeBlock> parsedBlocks = scheduleParserHelper.parseToTimeBlocks(rawAiJson, saved.getScheduleID());
        if (parsedBlocks.isEmpty()) {
            throw new IllegalStateException(
                    "No valid schedule classes were found. Please upload a clearer image/PDF or paste your schedule text."
            );
        }

        // Save all unverified TimeBlocks (isVerified = false) to MySQL
        List<TimeBlock> persistedBlocks = timeBlockRepository.saveAll(parsedBlocks);

        saved.setRawAiJson(scheduleParserHelper.toJson(persistedBlocks));
        saved.setParsingStatus("COMPLETED");
        saved.setErrorMessage(null);

        SubmittedSchedule completed = submittedScheduleRepository.save(saved);
        completed.setParsedBlocks(persistedBlocks);
        return completed;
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
}
