package com.cituccs.studyflow.Security;

import com.cituccs.studyflow.DTO.PushSubscriptionRequest;
import com.cituccs.studyflow.Entity.PushSubscription;
import com.cituccs.studyflow.Entity.SubmittedSchedule;
import com.cituccs.studyflow.Repository.BlockNoteRepository;
import com.cituccs.studyflow.Repository.PushSubscriptionRepository;
import com.cituccs.studyflow.Repository.ScheduleRepository;
import com.cituccs.studyflow.Repository.SubmittedScheduleRepository;
import com.cituccs.studyflow.Repository.TimeBlockRepository;
import com.cituccs.studyflow.Repository.UserRepository;
import com.cituccs.studyflow.Service.EmailService;
import com.cituccs.studyflow.Service.GeminiOcrService;
import com.cituccs.studyflow.Service.ReminderService;
import com.cituccs.studyflow.Service.ScheduleParserHelper;
import com.cituccs.studyflow.Service.SubmittedScheduleService;
import com.cituccs.studyflow.Service.WebPushService;
import nl.martijndwars.webpush.PushService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SecurityPhase2Test {

    @Mock
    private PushSubscriptionRepository pushSubscriptionRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private PushService pushService;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void rateLimitFilterBlocksExcessAuthRequestsWith429() throws Exception {
        Clock fixed = Clock.fixed(Instant.parse("2026-06-15T00:00:00Z"), ZoneOffset.UTC);
        RateLimitFilter filter = new RateLimitFilter(2, 2, Duration.ofMinutes(1), fixed);

        for (int i = 1; i <= 2; i++) {
            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/users/login");
            req.setRemoteAddr("203.0.113.10");
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(req, res, new MockFilterChain());
            assertEquals(200, res.getStatus(), "Request " + i + " should be allowed");
        }

        // 3rd login attempt from the same IP in the same minute is rejected with 429
        MockHttpServletRequest blockedReq = new MockHttpServletRequest("POST", "/api/users/login");
        blockedReq.setRemoteAddr("203.0.113.10");
        MockHttpServletResponse blockedRes = new MockHttpServletResponse();
        filter.doFilter(blockedReq, blockedRes, new MockFilterChain());

        assertEquals(429, blockedRes.getStatus());
        assertEquals("60", blockedRes.getHeader("Retry-After"));
        assertTrue(blockedRes.getContentAsString().contains("Too many requests"));

        // Non-POST requests are never rate-limited and pass through once cleanly
        MockHttpServletRequest getReq = new MockHttpServletRequest("GET", "/api/users/login");
        getReq.setRemoteAddr("203.0.113.10");
        MockHttpServletResponse getRes = new MockHttpServletResponse();
        filter.doFilter(getReq, getRes, new MockFilterChain());
        assertEquals(200, getRes.getStatus());
    }

    @Test
    void rateLimitFilterThrottlesOcrPerAuthenticatedUserOnSharedWifi() throws Exception {
        Clock fixed = Clock.fixed(Instant.parse("2026-06-15T00:00:00Z"), ZoneOffset.UTC);
        RateLimitFilter filter = new RateLimitFilter(5, 1, Duration.ofMinutes(1), fixed);

        // User #1 uses their 1 OCR request from shared campus Wi-Fi IP
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(new AuthPrincipal(1, "user1@cit.edu"), null, List.of()));

        MockHttpServletRequest u1First = new MockHttpServletRequest("POST", "/api/schedules/5/submit");
        u1First.setRemoteAddr("198.51.100.7");
        MockHttpServletResponse u1FirstRes = new MockHttpServletResponse();
        filter.doFilter(u1First, u1FirstRes, new MockFilterChain());
        assertEquals(200, u1FirstRes.getStatus());

        // User #1's 2nd OCR request is blocked with 429
        MockHttpServletRequest u1Second = new MockHttpServletRequest("POST", "/api/schedules/5/submit/upload");
        u1Second.setRemoteAddr("198.51.100.7");
        MockHttpServletResponse u1SecondRes = new MockHttpServletResponse();
        filter.doFilter(u1Second, u1SecondRes, new MockFilterChain());
        assertEquals(429, u1SecondRes.getStatus());

        // User #2 on the EXACT same campus Wi-Fi IP still gets their own quota
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(new AuthPrincipal(2, "user2@cit.edu"), null, List.of()));

        MockHttpServletRequest u2First = new MockHttpServletRequest("POST", "/api/schedules/9/submit");
        u2First.setRemoteAddr("198.51.100.7");
        MockHttpServletResponse u2FirstRes = new MockHttpServletResponse();
        filter.doFilter(u2First, u2FirstRes, new MockFilterChain());
        assertEquals(200, u2FirstRes.getStatus());
    }

    @Test
    void rateLimitFilterIgnoresSpoofedXForwardedForHeaders() throws Exception {
        Clock fixed = Clock.fixed(Instant.parse("2026-06-15T00:00:00Z"), ZoneOffset.UTC);
        RateLimitFilter filter = new RateLimitFilter(1, 1, Duration.ofMinutes(1), fixed);

        MockHttpServletRequest req1 = new MockHttpServletRequest("POST", "/api/users/login");
        req1.setRemoteAddr("203.0.113.50");
        req1.addHeader("X-Forwarded-For", "1.1.1.1");
        MockHttpServletResponse res1 = new MockHttpServletResponse();
        filter.doFilter(req1, res1, new MockFilterChain());
        assertEquals(200, res1.getStatus());

        // Rotating a fake left-most X-Forwarded-For header must NOT bypass the IP rate limit
        MockHttpServletRequest req2 = new MockHttpServletRequest("POST", "/api/users/login");
        req2.setRemoteAddr("203.0.113.50");
        req2.addHeader("X-Forwarded-For", "2.2.2.2");
        MockHttpServletResponse res2 = new MockHttpServletResponse();
        filter.doFilter(req2, res2, new MockFilterChain());
        assertEquals(429, res2.getStatus());
    }

    @Test
    void emailServiceFailsFastInProdWhenProviderIsConsoleOrApiKeyMissing() {
        assertThrows(IllegalStateException.class, () ->
                new EmailService("console", "", "StudyFlow <onboarding@resend.dev>", "https://api.resend.com", "prod"));
        assertThrows(IllegalStateException.class, () ->
                new EmailService("resend", "", "StudyFlow <noreply@studyflow.app>", "https://api.resend.com", "prod"));
    }

    @Test
    void webPushRejectsPrivateAndUnknownHosts() throws Exception {
        when(userRepository.existsById(1)).thenReturn(true);

        WebPushService.HostResolver loopbackResolver =
                host -> new InetAddress[]{InetAddress.getByAddress(host, new byte[]{127, 0, 0, 1})};

        WebPushService service = new WebPushService(
                pushSubscriptionRepository, userRepository, new ObjectMapper(),
                "TEST_KEY", pushService, loopbackResolver
        );

        // Unknown host outside push provider allowlist
        PushSubscriptionRequest unknownHost = buildPushRequest("https://evil.example.com/push");
        assertThrows(IllegalArgumentException.class, () -> service.upsertSubscription(1, unknownHost));

        // Non-standard port on an allowlisted host
        PushSubscriptionRequest customPort = buildPushRequest("https://fcm.googleapis.com:8443/fcm/send/1");
        assertThrows(IllegalArgumentException.class, () -> service.upsertSubscription(1, customPort));

        // Allowlisted host that resolves to loopback 127.0.0.1 (SSRF / DNS rebinding)
        PushSubscriptionRequest loopbackHost = buildPushRequest("https://fcm.googleapis.com/fcm/send/1");
        assertThrows(IllegalArgumentException.class, () -> service.upsertSubscription(1, loopbackHost));
    }

    @Test
    void submittedScheduleRejectsSpoofedMagicBytesAndOversizedText() {
        ScheduleRepository scheduleRepo = mock(ScheduleRepository.class);
        when(scheduleRepo.existsById(1)).thenReturn(true);

        SubmittedScheduleService service = new SubmittedScheduleService(
                mock(SubmittedScheduleRepository.class),
                scheduleRepo,
                mock(TimeBlockRepository.class),
                mock(BlockNoteRepository.class),
                mock(ReminderService.class),
                mock(GeminiOcrService.class),
                mock(ScheduleParserHelper.class),
                mock(TransactionTemplate.class)
        );

        // Spoofed PNG: extension & Content-Type claim image/png, but bytes are plain text
        MockMultipartFile fakePng = new MockMultipartFile(
                "file", "fake.png", "image/png", "not a real png".getBytes(StandardCharsets.UTF_8));
        assertThrows(IllegalArgumentException.class, () -> service.submitFileSchedule(1, fakePng, true));

        // Spoofed TXT containing a null byte (disguised binary)
        MockMultipartFile binaryTxt = new MockMultipartFile(
                "file", "notes.txt", "text/plain", new byte[]{0x41, 0x00, 0x42});
        assertThrows(IllegalArgumentException.class, () -> service.submitFileSchedule(1, binaryTxt, true));

        // Oversized pasted text (> 20,000 characters)
        SubmittedSchedule oversized = new SubmittedSchedule();
        oversized.setInputFormat("TEXT");
        oversized.setFilePathOrText("A".repeat(SubmittedScheduleService.MAX_SCHEDULE_TEXT_LENGTH + 1));
        assertThrows(IllegalArgumentException.class, () -> service.submitSchedule(1, oversized, true));
    }

    @Test
    void pushSubscriptionJsonHidesP256dhAndAuth() {
        PushSubscription sub = new PushSubscription();
        sub.setSubscriptionID(1);
        sub.setUserID(5);
        sub.setEndpoint("https://fcm.googleapis.com/fcm/send/abc");
        sub.setP256dh("secret-p256dh");
        sub.setAuth("secret-auth");

        String json = new ObjectMapper().writeValueAsString(sub);

        assertFalse(json.contains("secret-p256dh"));
        assertFalse(json.contains("secret-auth"));
        assertTrue(json.contains("https://fcm.googleapis.com/fcm/send/abc"));
    }

    @Test
    void geminiErrorDoesNotLeakEnvOrKeyNames() {
        GeminiOcrService unconfigured = new GeminiOcrService(
                new ObjectMapper(), "gemini", "", "gemini-3.5-flash-lite", "https://generativelanguage.googleapis.com");

        IllegalStateException ex = assertThrows(
                IllegalStateException.class,
                () -> unconfigured.extractFromText("CSIT321 MON 9:00-10:30")
        );

        assertFalse(ex.getMessage().contains("GEMINI_API_KEY"));
        assertFalse(ex.getMessage().contains(".env"));
    }

    private PushSubscriptionRequest buildPushRequest(String endpoint) {
        PushSubscriptionRequest req = new PushSubscriptionRequest();
        req.setEndpoint(endpoint);
        req.setP256dh("p256dh-val");
        req.setAuth("auth-val");
        return req;
    }
}
