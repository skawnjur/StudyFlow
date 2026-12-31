package com.cituccs.studyflow.Security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * In-memory sliding-window rate limiter for auth and AI/OCR endpoints.
 *
 * Wired AFTER JwtAuthFilter in SecurityConfig so OCR routes can throttle by
 * authenticated userId while public login/register routes throttle by client IP.
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private static final Pattern OCR_SUBMIT_PATH =
            Pattern.compile("^/api/schedules/\\d+/submit(?:/upload)?$");
    private static final int MAX_TRACKED_KEYS = 2_000;

    private final int authLimitPerWindow;
    private final int ocrLimitPerWindow;
    private final long windowMillis;
    private final Clock clock;
    private final ConcurrentHashMap<String, Deque<Long>> requestWindows = new ConcurrentHashMap<>();

    @Autowired
    public RateLimitFilter(
            @Value("${studyflow.security.rate-limit.auth-per-minute:15}") int authLimitPerWindow,
            @Value("${studyflow.security.rate-limit.ocr-per-minute:10}") int ocrLimitPerWindow) {
        this(authLimitPerWindow, ocrLimitPerWindow, Duration.ofMinutes(1), Clock.systemUTC());
    }

    // Package-private constructor so unit tests can inject a fixed Clock and small limits.
    RateLimitFilter(int authLimitPerWindow, int ocrLimitPerWindow, Duration window, Clock clock) {
        this.authLimitPerWindow = Math.max(1, authLimitPerWindow);
        this.ocrLimitPerWindow = Math.max(1, ocrLimitPerWindow);
        this.windowMillis = Math.max(1_000L, window.toMillis());
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        if (!HttpMethod.POST.matches(request.getMethod())) {
            filterChain.doFilter(request, response);
            return;
        }
        String path = request.getRequestURI();
        if (path == null) {
            filterChain.doFilter(request, response);
            return;
        }

        String bucketKey = null;
        int limit = 0;

        if ("/api/users/login".equals(path)
                || "/api/users/register".equals(path)
                || "/api/users/google".equals(path)
                || "/api/users/forgot-password".equals(path)
                || "/api/users/reset-password".equals(path)) {
            bucketKey = "auth:" + resolveClientIp(request);
            limit = authLimitPerWindow;
        } else if (OCR_SUBMIT_PATH.matcher(path).matches()) {
            bucketKey = "ocr:" + resolveUserOrIpKey(request);
            limit = ocrLimitPerWindow;
        }

        if (bucketKey != null && !tryConsume(bucketKey, limit)) {
            long retryAfterSeconds = Math.max(1L, windowMillis / 1_000L);
            response.setStatus(429);
            response.setHeader("Retry-After", String.valueOf(retryAfterSeconds));
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.getWriter().write("{\"error\":\"Too many requests. Please wait a moment and try again.\"}");
            return;
        }

        filterChain.doFilter(request, response);
    }

    boolean tryConsume(String bucketKey, int limit) {
        long nowMs = clock.millis();
        long cutOffMs = nowMs - windowMillis;

        if (!requestWindows.containsKey(bucketKey) && requestWindows.size() >= MAX_TRACKED_KEYS) {
            pruneStaleBuckets(cutOffMs);
            if (requestWindows.size() >= MAX_TRACKED_KEYS) {
                // Hard memory cap: fail closed for brand-new keys under flood conditions (512MB container safety).
                return false;
            }
        }

        Deque<Long> timestamps = requestWindows.computeIfAbsent(bucketKey, ignored -> new ArrayDeque<>());
        synchronized (timestamps) {
            while (!timestamps.isEmpty() && timestamps.peekFirst() <= cutOffMs) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= limit) {
                return false;
            }
            timestamps.addLast(nowMs);
            return true;
        }
    }

    private void pruneStaleBuckets(long cutoffMs) {
        requestWindows.entrySet().removeIf(entry -> {
            Deque<Long> q = entry.getValue();
            synchronized (q) {
                while (!q.isEmpty() && q.peekFirst() <= cutoffMs) {
                    q.pollFirst();
                }
                return q.isEmpty();
            }
        });
    }

    private String resolveUserOrIpKey(HttpServletRequest request) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuthPrincipal principal) {
            return "user:" + principal.userId();
        }
        return "ip:" + resolveClientIp(request);
    }

    private String resolveClientIp(HttpServletRequest request) {
        // Rely on Tomcat's server.forward-headers-strategy=native so trusted reverse proxies
        // populate getRemoteAddr() safely without letting callers spoof left-most X-Forwarded-For.
        String remoteAddr = request.getRemoteAddr();
        return (remoteAddr != null && !remoteAddr.isBlank()) ? remoteAddr.trim() : "unknown";
    }
}
