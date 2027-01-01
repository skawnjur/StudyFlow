package com.cituccs.studyflow.Service;

import com.cituccs.studyflow.DTO.PushDeliverySummary;
import com.cituccs.studyflow.DTO.PushNotificationPayload;
import com.cituccs.studyflow.DTO.PushSubscriptionRequest;
import com.cituccs.studyflow.Entity.PushSubscription;
import com.cituccs.studyflow.Repository.PushSubscriptionRepository;
import com.cituccs.studyflow.Repository.UserRepository;
import nl.martijndwars.webpush.Encoding;
import nl.martijndwars.webpush.Notification;
import nl.martijndwars.webpush.PushService;
import org.apache.http.HttpResponse;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.Security;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;

@Service
public class WebPushService {

    @FunctionalInterface
    public interface HostResolver {
        InetAddress[] resolve(String host) throws UnknownHostException;
    }

    private static final Logger log = LoggerFactory.getLogger(WebPushService.class);
    private static final int MAX_ENDPOINT_LENGTH = 2048;
    private static final int MAX_P256DH_LENGTH = 512;
    private static final int MAX_AUTH_LENGTH = 256;
    private static final int MAX_USER_AGENT_LENGTH = 512;

    // Allowlisted Web Push provider domains (Chrome/Edge FCM, Firefox AutoPush, Safari/iOS APNs, Windows WNS).
    private static final Set<String> ALLOWED_EXACT_PUSH_HOSTS = Set.of(
            "fcm.googleapis.com",
            "android.googleapis.com",
            "updates.push.services.mozilla.com",
            "web.push.apple.com"
    );
    private static final List<String> ALLOWED_PUSH_HOST_SUFFIXES = List.of(
            ".push.services.mozilla.com",
            ".push.apple.com",
            ".notify.windows.com"
    );

    private final PushSubscriptionRepository pushSubscriptionRepository;
    private final UserRepository userRepository;
    private final ObjectMapper objectMapper;
    private final String vapidPublicKey;
    private final PushService pushService;
    private final HostResolver hostResolver;

    @Autowired
    public WebPushService(PushSubscriptionRepository pushSubscriptionRepository,
                          UserRepository userRepository,
                          ObjectMapper objectMapper,
                          @Value("${studyflow.push.vapid.public-key:}") String vapidPublicKey,
                          @Value("${studyflow.push.vapid.private-key:}") String vapidPrivateKey,
                          @Value("${studyflow.push.vapid.subject:mailto:admin@studyflow.app}") String vapidSubject) {
        this.pushSubscriptionRepository = pushSubscriptionRepository;
        this.userRepository = userRepository;
        this.objectMapper = objectMapper;
        this.vapidPublicKey = vapidPublicKey != null ? vapidPublicKey.trim() : "";
        ensureBouncyCastleRegistered();
        this.pushService = initializePushService(this.vapidPublicKey, vapidPrivateKey, vapidSubject);
        this.hostResolver = InetAddress::getAllByName;
    }

    // Constructor for unit tests injecting a mocked PushService (uses deterministic public IP resolver offline)
    public WebPushService(PushSubscriptionRepository pushSubscriptionRepository,
                          UserRepository userRepository,
                          ObjectMapper objectMapper,
                          String vapidPublicKey,
                          PushService pushService) {
        this(pushSubscriptionRepository, userRepository, objectMapper, vapidPublicKey, pushService,
                host -> new InetAddress[]{InetAddress.getByAddress(host, new byte[]{(byte) 142, (byte) 250, (byte) 190, 78})});
    }

    // Constructor for unit tests exercising custom DNS resolution / SSRF scenarios deterministically
    public WebPushService(PushSubscriptionRepository pushSubscriptionRepository,
                          UserRepository userRepository,
                          ObjectMapper objectMapper,
                          String vapidPublicKey,
                          PushService pushService,
                          HostResolver hostResolver) {
        this.pushSubscriptionRepository = pushSubscriptionRepository;
        this.userRepository = userRepository;
        this.objectMapper = objectMapper;
        this.vapidPublicKey = vapidPublicKey != null ? vapidPublicKey.trim() : "";
        ensureBouncyCastleRegistered();
        this.pushService = pushService;
        this.hostResolver = hostResolver != null ? hostResolver : InetAddress::getAllByName;
    }

    public static synchronized void ensureBouncyCastleRegistered() {
        if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
            Security.addProvider(new BouncyCastleProvider());
        }
    }

    private PushService initializePushService(String publicKey, String privateKey, String subject) {
        String trimmedPrivate = privateKey != null ? privateKey.trim() : "";
        String trimmedSubject = (subject != null && !subject.isBlank()) ? subject.trim() : "mailto:admin@studyflow.app";

        if (publicKey.isBlank() || trimmedPrivate.isBlank()) {
            log.warn("Web Push delivery is disabled because VAPID keys are not configured.");
            return null;
        }

        try {
            return new PushService(publicKey, trimmedPrivate, trimmedSubject);
        } catch (GeneralSecurityException | IllegalArgumentException ex) {
            log.warn("Web Push delivery is disabled due to invalid VAPID configuration: {}", ex.getMessage());
            return null;
        }
    }

    public boolean isConfigured() {
        return pushService != null && !vapidPublicKey.isBlank();
    }

    public String getVapidPublicKey() {
        return vapidPublicKey;
    }

    public UpsertResult upsertSubscription(int userId, PushSubscriptionRequest request) {
        if (!userRepository.existsById(userId)) {
            throw new NoSuchElementException("User not found");
        }
        ValidatedSubscription validated = validateRequest(request);
        String endpointHash = PushSubscription.hashEndpoint(validated.endpoint());
        LocalDateTime now = LocalDateTime.now();

        Optional<PushSubscription> existingOpt = pushSubscriptionRepository.findByEndpointHash(endpointHash);
        if (existingOpt.isPresent()) {
            PushSubscription existing = existingOpt.get();
            if (existing.getUserID() != userId) {
                throw new SubscriptionOwnershipException("Push subscription endpoint belongs to another user.");
            }
            existing.setEndpoint(validated.endpoint());
            existing.setP256dh(validated.p256dh());
            existing.setAuth(validated.auth());
            if (validated.timezone() != null) {
                existing.setTimezone(validated.timezone());
            }
            if (validated.userAgent() != null) {
                existing.setUserAgent(validated.userAgent());
            }
            existing.setUpdatedAt(now);
            return new UpsertResult(pushSubscriptionRepository.save(existing), false);
        }

        PushSubscription subscription = new PushSubscription();
        subscription.setUserID(userId);
        subscription.setEndpoint(validated.endpoint());
        subscription.setP256dh(validated.p256dh());
        subscription.setAuth(validated.auth());
        subscription.setTimezone(validated.timezone());
        subscription.setUserAgent(validated.userAgent());
        subscription.setCreatedAt(now);
        subscription.setUpdatedAt(now);
        return new UpsertResult(pushSubscriptionRepository.save(subscription), true);
    }

    public DeleteStatus deleteSubscription(int userId, String endpoint) {
        if (endpoint == null || endpoint.isBlank()) {
            throw new IllegalArgumentException("A valid push subscription endpoint is required.");
        }
        String endpointHash = PushSubscription.hashEndpoint(endpoint.trim());
        Optional<PushSubscription> existingOpt = pushSubscriptionRepository.findByEndpointHash(endpointHash);
        if (existingOpt.isEmpty()) {
            return DeleteStatus.NOT_FOUND;
        }
        PushSubscription existing = existingOpt.get();
        if (existing.getUserID() != userId) {
            return DeleteStatus.FORBIDDEN;
        }
        pushSubscriptionRepository.delete(existing);
        return DeleteStatus.DELETED;
    }

    public PushDeliverySummary sendTestNotification(int userId) {
        if (!userRepository.existsById(userId)) {
            throw new NoSuchElementException("User not found");
        }
        List<PushSubscription> subscriptions = pushSubscriptionRepository.findByUserIDOrderByUpdatedAtDesc(userId);
        ZoneId zoneId = resolveZoneFromSubscriptions(subscriptions);
        String startsAt = ZonedDateTime.ofInstant(Instant.now(), zoneId).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);

        PushNotificationPayload payload = new PushNotificationPayload(
                null,
                null,
                "StudyFlow Test Notification",
                "Push notifications are enabled and ready for your StudyFlow schedule.",
                "studyflow-test-" + userId,
                "/",
                startsAt,
                0
        );
        payload.setUserId(userId);
        return sendToSubscriptions(subscriptions, payload);
    }

    public PushDeliverySummary sendToUser(int userId, PushNotificationPayload payload) {
        List<PushSubscription> subscriptions = pushSubscriptionRepository.findByUserIDOrderByUpdatedAtDesc(userId);
        return sendToSubscriptions(subscriptions, payload);
    }

    public PushDeliverySummary sendToSubscriptions(List<PushSubscription> subscriptions, PushNotificationPayload payload) {
        if (!isConfigured()) {
            log.warn("Skipping Web Push delivery because VAPID keys are not configured.");
            return PushDeliverySummary.disabled();
        }
        if (subscriptions == null || subscriptions.isEmpty()) {
            return new PushDeliverySummary(0, 0, 0, 0, true);
        }

        byte[] payloadBytes;
        try {
            payloadBytes = objectMapper.writeValueAsString(payload).getBytes(StandardCharsets.UTF_8);
        } catch (Exception ex) {
            log.error("Failed to serialize push notification payload: {}", ex.getMessage());
            return new PushDeliverySummary(subscriptions.size(), 0, subscriptions.size(), 0, true);
        }

        int attempted = 0;
        int delivered = 0;
        int failed = 0;
        int removedStale = 0;
        Set<String> seenEndpoints = new LinkedHashSet<>();

        for (PushSubscription subscription : subscriptions) {
            if (subscription == null || subscription.getEndpoint() == null || subscription.getEndpoint().isBlank()) {
                continue;
            }
            String dedupeKey = subscription.getEndpointHash() != null
                    ? subscription.getEndpointHash()
                    : PushSubscription.hashEndpoint(subscription.getEndpoint());
            if (!seenEndpoints.add(dedupeKey)) {
                continue;
            }

            attempted++;
            try {
                // Re-validate endpoint host and resolved IPs before every outbound push (SSRF / DNS rebinding defense).
                validatePushEndpoint(subscription.getEndpoint());
                Notification notification = new Notification(
                        subscription.getEndpoint(),
                        subscription.getP256dh(),
                        subscription.getAuth(),
                        payloadBytes
                );
                HttpResponse response = pushService.send(notification, Encoding.AES128GCM);
                int statusCode = (response != null && response.getStatusLine() != null)
                        ? response.getStatusLine().getStatusCode()
                        : 0;

                if (statusCode >= 200 && statusCode < 300) {
                    delivered++;
                } else if (statusCode == 404 || statusCode == 410) {
                    log.info("Removing stale push subscription {} for user {} after HTTP {}",
                            subscription.getSubscriptionID(), subscription.getUserID(), statusCode);
                    pushSubscriptionRepository.delete(subscription);
                    removedStale++;
                    failed++;
                } else {
                    log.warn("Push delivery failed for subscription {} (user {}) with HTTP status {}",
                            subscription.getSubscriptionID(), subscription.getUserID(), statusCode);
                    failed++;
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                log.warn("Push delivery interrupted for subscription {} (user {})",
                        subscription.getSubscriptionID(), subscription.getUserID());
                failed++;
            } catch (Exception ex) {
                log.warn("Push delivery error for subscription {} (user {}): {}",
                        subscription.getSubscriptionID(), subscription.getUserID(), ex.getMessage());
                failed++;
            }
        }

        return new PushDeliverySummary(attempted, delivered, failed, removedStale, true);
    }

    public static ZoneId resolveZoneFromSubscriptions(List<PushSubscription> subscriptions) {
        if (subscriptions != null) {
            for (PushSubscription subscription : subscriptions) {
                if (subscription == null || subscription.getTimezone() == null || subscription.getTimezone().isBlank()) {
                    continue;
                }
                try {
                    return ZoneId.of(subscription.getTimezone().trim());
                } catch (Exception ignored) {
                    // Fall through to next subscription or UTC fallback
                }
            }
        }
        return ZoneId.of("UTC");
    }

    private ValidatedSubscription validateRequest(PushSubscriptionRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Push subscription payload is required.");
        }

        String endpoint = request.getEndpoint() != null ? request.getEndpoint().trim() : "";
        validatePushEndpoint(endpoint);

        String p256dh = request.resolveP256dh() != null ? request.resolveP256dh().trim() : "";
        if (p256dh.isEmpty() || p256dh.length() > MAX_P256DH_LENGTH) {
            throw new IllegalArgumentException("A valid p256dh public key is required.");
        }

        String auth = request.resolveAuth() != null ? request.resolveAuth().trim() : "";
        if (auth.isEmpty() || auth.length() > MAX_AUTH_LENGTH) {
            throw new IllegalArgumentException("A valid auth secret is required.");
        }

        String timezone = null;
        if (request.getTimezone() != null && !request.getTimezone().isBlank()) {
            String candidateTz = request.getTimezone().trim();
            try {
                timezone = ZoneId.of(candidateTz).getId();
            } catch (Exception ex) {
                throw new IllegalArgumentException("Invalid IANA timezone: " + candidateTz);
            }
        }

        String userAgent = null;
        if (request.getUserAgent() != null && !request.getUserAgent().isBlank()) {
            String trimmedUa = request.getUserAgent().trim();
            userAgent = trimmedUa.length() > MAX_USER_AGENT_LENGTH
                    ? trimmedUa.substring(0, MAX_USER_AGENT_LENGTH)
                    : trimmedUa;
        }

        return new ValidatedSubscription(endpoint, p256dh, auth, timezone, userAgent);
    }

    void validatePushEndpoint(String endpoint) {
        if (endpoint == null || endpoint.isBlank() || endpoint.length() > MAX_ENDPOINT_LENGTH) {
            throw new IllegalArgumentException("A valid push endpoint URL is required.");
        }
        URI uri;
        try {
            uri = URI.create(endpoint.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Push endpoint must be a valid URL.");
        }
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getHost().isBlank()) {
            throw new IllegalArgumentException("Push endpoint must use HTTPS with a valid host.");
        }
        if (uri.getUserInfo() != null) {
            throw new IllegalArgumentException("Push endpoint must not include embedded credentials.");
        }
        if (uri.getPort() != -1 && uri.getPort() != 443) {
            throw new IllegalArgumentException("Push endpoint must use the default HTTPS port (443).");
        }

        String normalizedHost = uri.getHost().toLowerCase(Locale.ENGLISH);
        if (normalizedHost.endsWith(".")) {
            normalizedHost = normalizedHost.substring(0, normalizedHost.length() - 1);
        }
        if (!isAllowedPushHost(normalizedHost)) {
            throw new IllegalArgumentException("Push endpoint host is not a recognized Web Push service.");
        }

        InetAddress[] addresses;
        try {
            addresses = hostResolver.resolve(normalizedHost);
        } catch (UnknownHostException ex) {
            throw new IllegalArgumentException("Push endpoint host could not be resolved.");
        }
        if (addresses == null || addresses.length == 0) {
            throw new IllegalArgumentException("Push endpoint host could not be resolved.");
        }
        for (InetAddress address : addresses) {
            if (isBlockedAddress(address)) {
                throw new IllegalArgumentException("Push endpoint resolved to a restricted network address.");
            }
        }
    }

    static boolean isAllowedPushHost(String normalizedHost) {
        if (normalizedHost == null || normalizedHost.isBlank()) {
            return false;
        }
        if (ALLOWED_EXACT_PUSH_HOSTS.contains(normalizedHost)) {
            return true;
        }
        for (String suffix : ALLOWED_PUSH_HOST_SUFFIXES) {
            if (normalizedHost.endsWith(suffix) && normalizedHost.length() > suffix.length()) {
                return true;
            }
        }
        return false;
    }

    static boolean isBlockedAddress(InetAddress address) {
        if (address == null) {
            return true;
        }
        if (address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return true;
        }
        byte[] bytes = address.getAddress();
        if (bytes.length == 4) {
            int b0 = bytes[0] & 0xFF;
            int b1 = bytes[1] & 0xFF;
            // Block 0.0.0.0/8 ("this network") and 100.64.0.0/10 (Carrier-Grade NAT / internal cloud ranges)
            if (b0 == 0 || (b0 == 100 && b1 >= 64 && b1 <= 127)) {
                return true;
            }
        } else if (bytes.length == 16) {
            // Block IPv6 Unique Local Addresses (fc00::/7)
            if ((bytes[0] & 0xFE) == 0xFC) {
                return true;
            }
        }
        return false;
    }

    private record ValidatedSubscription(String endpoint, String p256dh, String auth, String timezone, String userAgent) {}

    public record UpsertResult(PushSubscription subscription, boolean created) {}

    public enum DeleteStatus {
        DELETED,
        NOT_FOUND,
        FORBIDDEN
    }

    public static class SubscriptionOwnershipException extends RuntimeException {
        public SubscriptionOwnershipException(String message) {
            super(message);
        }
    }
}
