package com.cituccs.studyflow.Controller;

import com.cituccs.studyflow.DTO.PushDeliverySummary;
import com.cituccs.studyflow.DTO.PushSubscriptionRequest;
import com.cituccs.studyflow.Security.OwnershipService;
import com.cituccs.studyflow.Security.SecurityUtils;
import com.cituccs.studyflow.Service.ReminderDispatchScheduler;
import com.cituccs.studyflow.Service.WebPushService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.NoSuchElementException;

@RestController
@RequestMapping("/api")
public class PushSubscriptionController {

    private final WebPushService webPushService;
    private final ReminderDispatchScheduler reminderDispatchScheduler;
    private final OwnershipService ownershipService;
    private final String dispatchToken;

    public PushSubscriptionController(WebPushService webPushService,
                                      ReminderDispatchScheduler reminderDispatchScheduler,
                                      OwnershipService ownershipService,
                                      @Value("${studyflow.reminders.dispatch-token:}") String dispatchToken) {
        this.webPushService = webPushService;
        this.reminderDispatchScheduler = reminderDispatchScheduler;
        this.ownershipService = ownershipService;
        this.dispatchToken = dispatchToken != null ? dispatchToken.trim() : "";
    }

    @GetMapping("/push/vapid-public-key")
    public ResponseEntity<Map<String, Object>> getVapidPublicKey() {
        if (!webPushService.isConfigured()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of(
                    "configured", false,
                    "publicKey", "",
                    "error", "Web Push notifications are not configured"
            ));
        }
        return ResponseEntity.ok(Map.of(
                "configured", true,
                "publicKey", webPushService.getVapidPublicKey()
        ));
    }

    @PostMapping("/users/{userId}/push-subscriptions")
    public ResponseEntity<?> upsertSubscription(@PathVariable int userId,
                                                @RequestBody PushSubscriptionRequest request,
                                                @RequestHeader(value = "User-Agent", required = false) String userAgentHeader) {
        ownershipService.assertSameUser(SecurityUtils.requireCurrentUserId(), userId);
        if (request != null && (request.getUserAgent() == null || request.getUserAgent().isBlank())
                && userAgentHeader != null && !userAgentHeader.isBlank()) {
            request.setUserAgent(userAgentHeader);
        }
        try {
            WebPushService.UpsertResult result = webPushService.upsertSubscription(userId, request);
            HttpStatus status = result.created() ? HttpStatus.CREATED : HttpStatus.OK;
            return ResponseEntity.status(status).body(result.subscription());
        } catch (NoSuchElementException ex) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", ex.getMessage()));
        } catch (WebPushService.SubscriptionOwnershipException ex) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", ex.getMessage()));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @DeleteMapping("/users/{userId}/push-subscriptions")
    public ResponseEntity<?> deleteSubscription(@PathVariable int userId,
                                                @RequestParam(value = "endpoint", required = false) String endpointParam,
                                                @RequestBody(required = false) Map<String, String> body) {
        ownershipService.assertSameUser(SecurityUtils.requireCurrentUserId(), userId);
        String endpoint = endpointParam;
        if ((endpoint == null || endpoint.isBlank()) && body != null) {
            endpoint = body.get("endpoint");
        }
        try {
            WebPushService.DeleteStatus status = webPushService.deleteSubscription(userId, endpoint);
            return switch (status) {
                case DELETED -> ResponseEntity.noContent().build();
                case NOT_FOUND -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(Map.of("error", "Push subscription not found"));
                case FORBIDDEN -> ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(Map.of("error", "Cannot delete a push subscription belonging to another user"));
            };
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @PostMapping("/users/{userId}/push-subscriptions/test")
    public ResponseEntity<?> sendTestNotification(@PathVariable int userId) {
        ownershipService.assertSameUser(SecurityUtils.requireCurrentUserId(), userId);
        if (!webPushService.isConfigured()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of(
                    "error", "Web Push notifications are not configured",
                    "pushEnabled", false
            ));
        }
        try {
            PushDeliverySummary summary = webPushService.sendTestNotification(userId);
            return ResponseEntity.ok(summary);
        } catch (NoSuchElementException ex) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", ex.getMessage()));
        }
    }

    @PostMapping("/internal/reminders/dispatch")
    public ResponseEntity<?> dispatchReminders(
            @RequestHeader(value = "X-Dispatch-Token", required = false) String providedToken) {
        if (dispatchToken.isEmpty()) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of(
                    "error", "Internal reminder dispatch is disabled because REMINDERS_DISPATCH_TOKEN is not configured"
            ));
        }
        if (providedToken == null || !isConstantTimeEqual(dispatchToken, providedToken.trim())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of(
                    "error", "Invalid or missing X-Dispatch-Token header"
            ));
        }

        ReminderDispatchScheduler.DispatchReport report = reminderDispatchScheduler.dispatchDueReminders();
        return ResponseEntity.ok(report);
    }

    private boolean isConstantTimeEqual(String expected, String actual) {
        byte[] expectedBytes = expected.getBytes(StandardCharsets.UTF_8);
        byte[] actualBytes = actual.getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expectedBytes, actualBytes);
    }
}
