package com.cituccs.studyflow.Service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Sends transactional emails (password reset codes) via Resend HTTP API in production,
 * or logs the code clearly to the server console in local development (`MAIL_PROVIDER=console`).
 */
@Service
public class EmailService {

    private static final Logger log = LoggerFactory.getLogger(EmailService.class);

    private final RestClient restClient;
    private final String provider;
    private final String resendApiKey;
    private final String fromAddress;

    public EmailService(@Value("${studyflow.mail.provider:console}") String provider,
                        @Value("${studyflow.mail.resend.api-key:}") String resendApiKey,
                        @Value("${studyflow.mail.from:StudyFlow <onboarding@resend.dev>}") String fromAddress,
                        @Value("${studyflow.mail.resend.base-url:https://api.resend.com}") String baseUrl,
                        @Value("${spring.profiles.active:}") String activeProfiles) {
        this.provider = provider != null ? provider.trim().toLowerCase(Locale.ENGLISH) : "console";
        this.resendApiKey = resendApiKey != null ? resendApiKey.trim() : "";
        this.fromAddress = (fromAddress != null && !fromAddress.isBlank())
                ? fromAddress.trim()
                : "StudyFlow <onboarding@resend.dev>";

        if (isProdProfile(activeProfiles)) {
            if ("console".equals(this.provider) || "mock".equals(this.provider)) {
                throw new IllegalStateException(
                        "MAIL_PROVIDER cannot be 'console' or 'mock' in production. Configure MAIL_PROVIDER=resend and RESEND_API_KEY.");
            }
            if ("resend".equals(this.provider) && this.resendApiKey.isBlank()) {
                throw new IllegalStateException(
                        "RESEND_API_KEY must be set when MAIL_PROVIDER=resend in production.");
            }
        }

        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(15));

        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .build();
    }

    public void sendPasswordResetCode(String toEmail, String fullName, String sixDigitCode, int expirationMinutes) {
        if ("console".equals(provider) || "mock".equals(provider)) {
            log.info("[StudyFlow Dev Mail] Password reset code for {} is {} (expires in {} minutes)",
                    toEmail, sixDigitCode, expirationMinutes);
            return;
        }

        if (!"resend".equals(provider)) {
            log.error("Unsupported MAIL_PROVIDER '{}'. Expected 'console' or 'resend'.", provider);
            return;
        }
        if (resendApiKey.isBlank()) {
            log.error("MAIL_PROVIDER=resend is set, but RESEND_API_KEY is missing. Skipping email send.");
            return;
        }

        String greeting = (fullName != null && !fullName.isBlank()) ? "Hi " + fullName.trim() + "," : "Hi there,";
        String textBody = greeting + "\n\n"
                + "We received a request to reset your StudyFlow password.\n"
                + "Your 6-digit reset code is: " + sixDigitCode + "\n\n"
                + "This code expires in " + expirationMinutes + " minutes and can only be used once.\n"
                + "If you didn't request this, you can safely ignore this email.\n\n"
                + "— StudyFlow";

        String htmlBody = "<div style=\"font-family:Inter,system-ui,sans-serif;max-width:460px;margin:0 auto;color:#09090B\">"
                + "<h2 style=\"margin:0 0 12px;font-size:18px\">Reset your StudyFlow password</h2>"
                + "<p style=\"margin:0 0 16px;color:#27272A;font-size:14px;line-height:1.5\">"
                + escapeHtml(greeting) + " Enter this 6-digit code in StudyFlow to choose a new password:</p>"
                + "<div style=\"font-family:monospace;font-size:28px;font-weight:700;letter-spacing:6px;"
                + "padding:14px 18px;background:#F4F4F5;border:1px solid #E4E4E7;border-radius:8px;text-align:center\">"
                + escapeHtml(sixDigitCode) + "</div>"
                + "<p style=\"margin:16px 0 0;color:#71717A;font-size:12px;line-height:1.5\">"
                + "This code expires in " + expirationMinutes + " minutes and can only be used once. "
                + "If you didn't request a password reset, you can safely ignore this email.</p>"
                + "</div>";

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("from", fromAddress);
        payload.put("to", List.of(toEmail));
        payload.put("subject", "Your StudyFlow password reset code: " + sixDigitCode);
        payload.put("text", textBody);
        payload.put("html", htmlBody);

        try {
            restClient.post()
                    .uri("/emails")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + resendApiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception ex) {
            // Log server-side without revealing email delivery failures to callers (preserves anti-enumeration).
            log.error("Failed to send password reset email via Resend for {}: {}", toEmail, ex.getMessage());
        }
    }

    private static boolean isProdProfile(String activeProfiles) {
        if (activeProfiles == null || activeProfiles.isBlank()) {
            return false;
        }
        for (String p : activeProfiles.split(",")) {
            if ("prod".equalsIgnoreCase(p.trim()) || "production".equalsIgnoreCase(p.trim())) {
                return true;
            }
        }
        return false;
    }

    private static String escapeHtml(String raw) {
        if (raw == null) return "";
        return raw.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
