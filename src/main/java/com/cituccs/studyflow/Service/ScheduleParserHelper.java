package com.cituccs.studyflow.Service;

import com.cituccs.studyflow.DTO.ParsedBlockDTO;
import com.cituccs.studyflow.Entity.TimeBlock;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class ScheduleParserHelper {

    private static final List<String> COLOR_PALETTE = List.of(
            "#3B82F6", "#10B981", "#F59E0B", "#8B5CF6",
            "#EC4899", "#06B6D4", "#EF4444", "#6366F1"
    );

    private static final int MAX_PARSED_BLOCKS = 100;
    private static final int MAX_COURSE_CODE_LEN = 50;
    private static final int MAX_TITLE_LEN = 200;
    private static final int MAX_ROOM_LEN = 150;

    private static final Set<String> VALID_BLOCK_TYPES = Set.of("CLASS", "STUDY", "PERS");
    private static final Set<String> VALID_PRIORITY_LEVELS = Set.of("HIGH", "MED", "LOW", "NONE");
    private static final Pattern CODE_FENCE = Pattern.compile("^```(?:json)?\\s*(.*?)\\s*```$", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);

    private static final List<DateTimeFormatter> TIME_PATTERNS = List.of(
            DateTimeFormatter.ofPattern("H:mm:ss"),
            DateTimeFormatter.ofPattern("H:mm"),
            new DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("h:mm:ss a").toFormatter(Locale.ENGLISH),
            new DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("h:mm a").toFormatter(Locale.ENGLISH),
            new DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("h:mma").toFormatter(Locale.ENGLISH),
            new DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("h a").toFormatter(Locale.ENGLISH)
    );

    private final ObjectMapper objectMapper;

    public ScheduleParserHelper(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    // Converts raw Gemini JSON text into validated, unverified TimeBlock entities
    public List<TimeBlock> parseToTimeBlocks(String rawJson, int scheduleId) {
        String cleaned = stripCodeFences(rawJson);
        if (cleaned.isEmpty()) {
            throw new IllegalStateException("AI returned empty schedule output.");
        }

        List<ParsedBlockDTO> dtos = readDtos(cleaned);
        List<TimeBlock> blocks = new ArrayList<>();
        Set<String> seenKeys = new LinkedHashSet<>();

        for (ParsedBlockDTO dto : dtos) {
            if (dto == null) {
                continue;
            }

            List<String> days = expandDays(dto.getDayOfWeek());
            LocalTime startTime = parseTime(dto.getStartTime());
            LocalTime endTime = parseTime(dto.getEndTime());

            // Skip entries with missing/invalid days or broken time ranges
            if (days.isEmpty() || startTime == null || endTime == null || !startTime.isBefore(endTime)) {
                continue;
            }

            String courseCode = truncate(cleanOrDefault(dto.getCourseCode(), ""), MAX_COURSE_CODE_LEN);
            String title = truncate(cleanOrDefault(dto.getTitle(), courseCode.isEmpty() ? "Untitled Class" : courseCode), MAX_TITLE_LEN);
            String room = truncate(cleanOrDefault(dto.getRoomLocation(), "TBA"), MAX_ROOM_LEN);
            String blockType = normalizeBlockType(dto.getBlockType());
            String priorityLevel = normalizePriorityLevel(dto.getPriorityLevel());
            String colorHex = pickColor(courseCode.isEmpty() ? title : courseCode);

            // Create one separate TimeBlock row for each individual day
            for (String day : days) {
                if (blocks.size() >= MAX_PARSED_BLOCKS) {
                    return blocks;
                }
                String dedupeKey = (courseCode + "|" + title + "|" + day + "|" + startTime + "|" + endTime)
                        .toUpperCase(Locale.ENGLISH);
                if (!seenKeys.add(dedupeKey)) {
                    continue;
                }

                TimeBlock block = new TimeBlock();
                block.setScheduleID(scheduleId);
                block.setBlockType(blockType);
                block.setCourseCode(courseCode);
                block.setTitle(title);
                block.setDayOfWeek(day);
                block.setStartTime(startTime);
                block.setEndTime(endTime);
                block.setRoomLocation(room);
                block.setPriorityLevel(priorityLevel);
                block.setColorHex(colorHex);
                block.setVerified(false); // Always requires student verification
                blocks.add(block);
            }
        }

        return blocks;
    }

    public String toJson(List<TimeBlock> blocks) {
        try {
            return objectMapper.writeValueAsString(blocks);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize parsed TimeBlocks to JSON.", ex);
        }
    }

    // Safely deserializes stored rawAiJson back into parsedBlocks for submission history
    public List<TimeBlock> fromJson(String rawAiJson) {
        if (rawAiJson == null || rawAiJson.isBlank()) {
            return List.of();
        }
        try {
            List<TimeBlock> blocks = objectMapper.readValue(rawAiJson, new TypeReference<List<TimeBlock>>() {});
            return blocks != null ? blocks : List.of();
        } catch (Exception ex) {
            return List.of();
        }
    }

    private String stripCodeFences(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        Matcher matcher = CODE_FENCE.matcher(trimmed);
        return matcher.matches() ? matcher.group(1).trim() : trimmed;
    }

    private List<ParsedBlockDTO> readDtos(String json) {
        try {
            JsonNode root = objectMapper.readTree(json);
            if (root.isArray()) {
                return objectMapper.convertValue(root, new TypeReference<List<ParsedBlockDTO>>() {});
            }
            throw new IllegalStateException("AI output was not a JSON array of schedule blocks.");
        } catch (IllegalStateException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException("AI returned invalid JSON that could not be parsed.", ex);
        }
    }

    // Splits compound day formats like "MWF", "TTh", "Mon/Wed", or "Tuesday" into ["MON", ...]
    private List<String> expandDays(String rawDay) {
        if (rawDay == null || rawDay.isBlank()) {
            return List.of();
        }
        String upper = rawDay.trim().toUpperCase(Locale.ENGLISH).replaceAll("\\bAND\\b", ",");
        String[] tokens = upper.split("[\\s,/&;-]+");
        Set<String> days = new LinkedHashSet<>();

        for (String token : tokens) {
            if (token.isBlank()) {
                continue;
            }
            String fullMatch = matchFullDay(token);
            if (fullMatch != null) {
                days.add(fullMatch);
            } else {
                parseCompactDays(token, days);
            }
        }
        return new ArrayList<>(days);
    }

    private String matchFullDay(String token) {
        return switch (token) {
            case "MON", "MONDAY" -> "MON";
            case "TUE", "TUES", "TUESDAY" -> "TUE";
            case "WED", "WEDS", "WEDNESDAY" -> "WED";
            case "THU", "THUR", "THURS", "THURSDAY", "TH" -> "THU";
            case "FRI", "FRIDAY" -> "FRI";
            case "SAT", "SATURDAY" -> "SAT";
            case "SUN", "SUNDAY", "SU" -> "SUN";
            default -> null;
        };
    }

    private void parseCompactDays(String token, Set<String> days) {
        int i = 0;
        while (i < token.length()) {
            // Check 2-letter codes (TH, SU) before 1-letter codes (T, S) so TTh -> TUE + THU
            if (token.startsWith("TH", i)) {
                days.add("THU");
                i += 2;
            } else if (token.startsWith("SU", i)) {
                days.add("SUN");
                i += 2;
            } else {
                switch (token.charAt(i)) {
                    case 'M' -> days.add("MON");
                    case 'T' -> days.add("TUE");
                    case 'W' -> days.add("WED");
                    case 'R' -> days.add("THU");
                    case 'F' -> days.add("FRI");
                    case 'S' -> days.add("SAT");
                    default -> { }
                }
                i++;
            }
        }
    }

    private LocalTime parseTime(String rawTime) {
        if (rawTime == null || rawTime.isBlank()) {
            return null;
        }
        String cleaned = rawTime.trim().replaceAll("\\s+", " ").toUpperCase(Locale.ENGLISH);
        for (DateTimeFormatter formatter : TIME_PATTERNS) {
            try {
                return LocalTime.parse(cleaned, formatter);
            } catch (DateTimeParseException ignored) {
                // Try next supported format
            }
        }
        return null;
    }

    private String cleanOrDefault(String value, String fallback) {
        return (value == null || value.isBlank()) ? fallback : value.trim();
    }

    private String truncate(String value, int maxLen) {
        return (value != null && value.length() > maxLen) ? value.substring(0, maxLen) : value;
    }

    private String normalizeBlockType(String raw) {
        if (raw == null || raw.isBlank()) {
            return "CLASS";
        }
        String normalized = raw.trim().toUpperCase(Locale.ENGLISH);
        if ("LAB".equals(normalized)) {
            return "CLASS";
        }
        if ("OTHER".equals(normalized) || "PERSONAL".equals(normalized)) {
            return "PERS";
        }
        if (VALID_BLOCK_TYPES.contains(normalized)) {
            return normalized;
        }
        return "CLASS";
    }

    private String normalizePriorityLevel(String raw) {
        if (raw == null || raw.isBlank()) {
            return "MED";
        }
        String normalized = raw.trim().toUpperCase(Locale.ENGLISH);
        if ("MEDIUM".equals(normalized)) {
            return "MED";
        }
        if (VALID_PRIORITY_LEVELS.contains(normalized)) {
            return normalized;
        }
        return "MED";
    }

    private String pickColor(String seed) {
        int idx = Math.floorMod(seed.toUpperCase(Locale.ENGLISH).hashCode(), COLOR_PALETTE.size());
        return COLOR_PALETTE.get(idx);
    }
}
