package com.cituccs.studyflow.Service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class GeminiOcrService {

    private static final Logger log = LoggerFactory.getLogger(GeminiOcrService.class);

    private static final String SYSTEM_INSTRUCTION = """
            You are StudyFlow's academic schedule OCR and extraction engine.
            Extract every class, lab, or recurring study session from the provided text, image, or PDF.

            Rules:
            1. Return ONLY a JSON array matching the schema (no markdown or commentary).
            2. Split compound days (like MWF, TTh, M-W-F, MTWThF) into SEPARATE objects, one per day.
            3. dayOfWeek must be one of: MON, TUE, WED, THU, FRI, SAT, SUN.
            4. startTime and endTime must be 24-hour HH:mm:ss format (e.g. "09:00:00", "13:30:00").
            5. blockType must be one of: CLASS (for lectures and labs), STUDY (for study sessions), or PERS (for personal activities).
            6. Use "TBA" for roomLocation if missing, and "" for courseCode if missing.
            7. Assign priorityLevel as HIGH, MED, or LOW using these rules:
               - HIGH: Core/major technical courses with lab units (Lab Units > 0), heavy programming/networking/math/engineering courses (e.g., App Dev, Networking, Discrete Structures, Capstone, or 3-hour lab sessions).
               - MED: Standard core major lecture courses without labs (e.g., Project Management, Testing & QA, theory lectures).
               - LOW: General Education (GE), humanities, social sciences, PE, NSTP, or minor subjects (e.g., Rizal, Ethics, PE).
               - Keep the exact same priorityLevel across all sessions of the same courseCode (e.g., both sessions of CSIT321 must share the same priorityLevel).
            8. If the input is blank, unreadable, or not a schedule, return an empty array []. Do not invent classes.
            """;

    private static final String USER_PROMPT =
            "Extract all class and study schedule blocks from this input following all rules.";

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String provider;
    private final String apiKey;
    private final String model;

    public GeminiOcrService(ObjectMapper objectMapper,
                            @Value("${studyflow.ai.provider:gemini}") String provider,
                            @Value("${studyflow.ai.gemini.api-key:}") String apiKey,
                            @Value("${studyflow.ai.gemini.model:gemini-3.5-flash-lite}") String model,
                            @Value("${studyflow.ai.gemini.base-url:https://generativelanguage.googleapis.com}") String baseUrl) {
        this.objectMapper = objectMapper;
        this.provider = provider != null ? provider.trim().toLowerCase(Locale.ENGLISH) : "gemini";
        this.apiKey = apiKey != null ? apiKey.trim() : "";
        this.model = (model != null && !model.isBlank()) ? model.trim() : "gemini-3.5-flash-lite";

        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(45));

        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .build();
    }

    // Extract schedule JSON from pasted text
    public String extractFromText(String rawText) {
        if ("mock".equals(provider)) {
            return generateMockJson();
        }
        if (rawText == null || rawText.isBlank()) {
            throw new IllegalStateException("Submitted schedule text is empty.");
        }

        List<Map<String, Object>> parts = List.of(
                Map.of("text", USER_PROMPT + "\n\nSchedule Text:\n" + rawText)
        );
        return callGeminiApi(parts);
    }

    // Extract schedule JSON from an uploaded image (PNG/JPG/WEBP) or PDF
    public String extractFromFile(byte[] fileBytes, String mimeType) {
        if ("mock".equals(provider)) {
            return generateMockJson();
        }
        if (fileBytes == null || fileBytes.length == 0) {
            throw new IllegalStateException("Uploaded file is empty.");
        }

        String base64Data = Base64.getEncoder().encodeToString(fileBytes);
        List<Map<String, Object>> parts = new ArrayList<>();
        parts.add(Map.of("text", USER_PROMPT));
        parts.add(Map.of(
                "inline_data", Map.of(
                        "mime_type", mimeType,
                        "data", base64Data
                )
        ));
        return callGeminiApi(parts);
    }

    private String callGeminiApi(List<Map<String, Object>> userParts) {
        if (apiKey.isBlank()) {
            log.error("Gemini OCR request rejected because GEMINI_API_KEY is not configured.");
            throw new IllegalStateException(
                    "AI schedule parsing is not configured on the server. Please try again later."
            );
        }

        Map<String, Object> requestBody = buildRequestBody(userParts);

        try {
            String responseBody = restClient.post()
                    .uri("/v1beta/models/{model}:generateContent", model)
                    .header("x-goog-api-key", apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(requestBody)
                    .retrieve()
                    .body(String.class);

            return extractTextFromResponse(responseBody);
        } catch (HttpClientErrorException ex) {
            int code = ex.getStatusCode().value();
            if (code == 401 || code == 403) {
                log.error("Gemini API rejected configured credentials (HTTP {}). Check GEMINI_API_KEY.", code);
                throw new IllegalStateException("AI schedule parsing is temporarily unavailable. Please try again later.");
            }
            if (code == 404) {
                log.error("Gemini model '{}' was not found (HTTP 404). Check GEMINI_MODEL.", model);
                throw new IllegalStateException("AI schedule parsing is temporarily unavailable. Please try again later.");
            }
            if (code == 429) {
                log.warn("Gemini API rate limit or quota exceeded (HTTP 429).");
                throw new IllegalStateException("AI schedule parser is busy right now. Please wait a moment and try again.");
            }
            log.warn("Gemini API rejected request with HTTP {}.", code);
            throw new IllegalStateException("Could not parse the submitted schedule. Please try a clearer image, PDF, or text.");
        } catch (HttpServerErrorException ex) {
            log.warn("Gemini upstream service error (HTTP {}).", ex.getStatusCode().value());
            throw new IllegalStateException("AI schedule service is temporarily unavailable. Please try again shortly.");
        } catch (ResourceAccessException ex) {
            log.warn("Could not reach Gemini API: {}", ex.getMessage());
            throw new IllegalStateException("Could not reach the AI schedule service. Please try again shortly.");
        }
    }

    private Map<String, Object> buildRequestBody(List<Map<String, Object>> userParts) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("system_instruction", Map.of(
                "parts", List.of(Map.of("text", SYSTEM_INSTRUCTION))
        ));
        body.put("contents", List.of(Map.of(
                "role", "user",
                "parts", userParts
        )));
        body.put("generationConfig", Map.of(
                "temperature", 0.1,
                "responseMimeType", "application/json",
                "responseSchema", buildResponseSchema()
        ));
        return body;
    }

    private Map<String, Object> buildResponseSchema() {
        Map<String, Object> itemProperties = new LinkedHashMap<>();
        itemProperties.put("courseCode", Map.of("type", "STRING"));
        itemProperties.put("title", Map.of("type", "STRING"));
        itemProperties.put("dayOfWeek", Map.of(
                "type", "STRING",
                "enum", List.of("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN")
        ));
        itemProperties.put("startTime", Map.of("type", "STRING"));
        itemProperties.put("endTime", Map.of("type", "STRING"));
        itemProperties.put("roomLocation", Map.of("type", "STRING"));
        itemProperties.put("blockType", Map.of(
                "type", "STRING",
                "enum", List.of("CLASS", "STUDY", "PERS")
        ));
        itemProperties.put("priorityLevel", Map.of(
                "type", "STRING",
                "enum", List.of("HIGH", "MED", "LOW")
        ));

        return Map.of(
                "type", "ARRAY",
                "items", Map.of(
                        "type", "OBJECT",
                        "properties", itemProperties,
                        "required", List.of("title", "dayOfWeek", "startTime", "endTime", "priorityLevel")
                )
        );
    }

    private String extractTextFromResponse(String responseBody) {
        if (responseBody == null || responseBody.isBlank()) {
            throw new IllegalStateException("Gemini returned an empty response.");
        }
        try {
            JsonNode root = objectMapper.readTree(responseBody);
            JsonNode candidates = root.path("candidates");
            if (!candidates.isArray() || candidates.isEmpty()) {
                throw new IllegalStateException("Gemini returned no schedule candidates.");
            }
            JsonNode parts = candidates.get(0).path("content").path("parts");
            if (!parts.isArray() || parts.isEmpty()) {
                throw new IllegalStateException("Gemini returned empty content parts.");
            }
            String text = parts.get(0).path("text").asString("").trim();
            if (text.isEmpty()) {
                throw new IllegalStateException("Gemini returned blank text.");
            }
            return text;
        } catch (IllegalStateException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to read Gemini API JSON response.", ex);
        }
    }

    private String generateMockJson() {
        return "["
                + "{\"courseCode\":\"CSIT321\",\"title\":\"App Dev\",\"dayOfWeek\":\"MON\",\"startTime\":\"09:00:00\",\"endTime\":\"10:30:00\",\"roomLocation\":\"NGE 201\",\"blockType\":\"CLASS\",\"priorityLevel\":\"HIGH\"},"
                + "{\"courseCode\":\"CSIT340\",\"title\":\"Networking\",\"dayOfWeek\":\"WED\",\"startTime\":\"13:00:00\",\"endTime\":\"14:30:00\",\"roomLocation\":\"GLE 302\",\"blockType\":\"CLASS\",\"priorityLevel\":\"HIGH\"},"
                + "{\"courseCode\":\"CSIT360\",\"title\":\"AI Fundamentals\",\"dayOfWeek\":\"FRI\",\"startTime\":\"10:30:00\",\"endTime\":\"12:00:00\",\"roomLocation\":\"NGE 305\",\"blockType\":\"CLASS\",\"priorityLevel\":\"MED\"}"
                + "]";
    }
}
