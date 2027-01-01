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
import org.apache.http.HttpVersion;
import org.apache.http.message.BasicHttpResponse;
import org.apache.http.message.BasicStatusLine;
import org.bouncycastle.jce.ECNamedCurveTable;
import org.bouncycastle.jce.interfaces.ECPublicKey;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class WebPushServiceTest {

    @Mock
    private PushSubscriptionRepository pushSubscriptionRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private PushService pushService;

    private ObjectMapper objectMapper;
    private WebPushService webPushService;

    private static String validP256dh;
    private static String validAuth;

    @BeforeAll
    static void generateValidClientKeys() throws Exception {
        WebPushService.ensureBouncyCastleRegistered();
        KeyPairGenerator keyGen = KeyPairGenerator.getInstance("EC", BouncyCastleProvider.PROVIDER_NAME);
        keyGen.initialize(ECNamedCurveTable.getParameterSpec("prime256v1"), new SecureRandom());
        KeyPair keyPair = keyGen.generateKeyPair();
        byte[] uncompressedPublic = ((ECPublicKey) keyPair.getPublic()).getQ().getEncoded(false);
        validP256dh = Base64.getUrlEncoder().withoutPadding().encodeToString(uncompressedPublic);

        byte[] authBytes = new byte[16];
        new SecureRandom().nextBytes(authBytes);
        validAuth = Base64.getUrlEncoder().withoutPadding().encodeToString(authBytes);
    }

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        webPushService = new WebPushService(
                pushSubscriptionRepository,
                userRepository,
                objectMapper,
                "TEST_VAPID_PUBLIC_KEY",
                pushService
        );
    }

    @Test
    void createsNewSubscription() {
        PushSubscriptionRequest req = createRequest("https://fcm.googleapis.com/fcm/send/abc", "Asia/Manila");
        when(userRepository.existsById(1)).thenReturn(true);
        when(pushSubscriptionRepository.findByEndpointHash(PushSubscription.hashEndpoint(req.getEndpoint())))
                .thenReturn(Optional.empty());
        when(pushSubscriptionRepository.save(any(PushSubscription.class)))
                .thenAnswer(inv -> {
                    PushSubscription saved = inv.getArgument(0);
                    saved.setSubscriptionID(101);
                    return saved;
                });

        WebPushService.UpsertResult result = webPushService.upsertSubscription(1, req);

        assertTrue(result.created());
        assertEquals(101, result.subscription().getSubscriptionID());
        assertEquals(1, result.subscription().getUserID());
        assertEquals("Asia/Manila", result.subscription().getTimezone());
        assertEquals(PushSubscription.hashEndpoint(req.getEndpoint()), result.subscription().getEndpointHash());
        assertNotNull(result.subscription().getCreatedAt());
        assertNotNull(result.subscription().getUpdatedAt());
    }

    @Test
    void upsertsExistingSubscriptionForSameUser() {
        String endpoint = "https://fcm.googleapis.com/fcm/send/existing";
        PushSubscription existing = createStoredSubscription(55, 1, endpoint, "UTC");

        PushSubscriptionRequest req = createRequest(endpoint, "Asia/Manila");
        req.setUserAgent("Mozilla/5.0 Mobile");

        when(userRepository.existsById(1)).thenReturn(true);
        when(pushSubscriptionRepository.findByEndpointHash(PushSubscription.hashEndpoint(endpoint)))
                .thenReturn(Optional.of(existing));
        when(pushSubscriptionRepository.save(any(PushSubscription.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        WebPushService.UpsertResult result = webPushService.upsertSubscription(1, req);

        assertFalse(result.created());
        assertEquals(55, result.subscription().getSubscriptionID());
        assertEquals("Asia/Manila", result.subscription().getTimezone());
        assertEquals("Mozilla/5.0 Mobile", result.subscription().getUserAgent());
    }

    @Test
    void rejectsDuplicateEndpointBelongingToAnotherUser() {
        String endpoint = "https://fcm.googleapis.com/fcm/send/shared-device";
        PushSubscription ownedByUser2 = createStoredSubscription(60, 2, endpoint, "Asia/Manila");
        PushSubscriptionRequest req = createRequest(endpoint, "Asia/Manila");

        when(userRepository.existsById(1)).thenReturn(true);
        when(pushSubscriptionRepository.findByEndpointHash(PushSubscription.hashEndpoint(endpoint)))
                .thenReturn(Optional.of(ownedByUser2));

        assertThrows(WebPushService.SubscriptionOwnershipException.class,
                () -> webPushService.upsertSubscription(1, req));
        verify(pushSubscriptionRepository, never()).save(any());
    }

    @Test
    void deletesOwnSubscriptionSafely() {
        String endpoint = "https://fcm.googleapis.com/fcm/send/mine";
        PushSubscription own = createStoredSubscription(70, 1, endpoint, "Asia/Manila");

        when(pushSubscriptionRepository.findByEndpointHash(PushSubscription.hashEndpoint(endpoint)))
                .thenReturn(Optional.of(own));

        WebPushService.DeleteStatus status = webPushService.deleteSubscription(1, endpoint);

        assertEquals(WebPushService.DeleteStatus.DELETED, status);
        verify(pushSubscriptionRepository).delete(own);
    }

    @Test
    void preventsDeletingAnotherUsersSubscription() {
        String endpoint = "https://fcm.googleapis.com/fcm/send/other";
        PushSubscription other = createStoredSubscription(71, 2, endpoint, "Asia/Manila");

        when(pushSubscriptionRepository.findByEndpointHash(PushSubscription.hashEndpoint(endpoint)))
                .thenReturn(Optional.of(other));

        WebPushService.DeleteStatus status = webPushService.deleteSubscription(1, endpoint);

        assertEquals(WebPushService.DeleteStatus.FORBIDDEN, status);
        verify(pushSubscriptionRepository, never()).delete(any());
    }

    @Test
    void sendsTestNotificationSuccessfullyWithExpectedPayload() throws Exception {
        PushSubscription sub = createStoredSubscription(80, 1, "https://fcm.googleapis.com/fcm/send/test", "Asia/Manila");
        when(userRepository.existsById(1)).thenReturn(true);
        when(pushSubscriptionRepository.findByUserIDOrderByUpdatedAtDesc(1)).thenReturn(List.of(sub));
        when(pushService.send(any(Notification.class), eq(Encoding.AES128GCM)))
                .thenReturn(mockHttpResponse(201));

        PushDeliverySummary summary = webPushService.sendTestNotification(1);

        assertTrue(summary.isPushEnabled());
        assertEquals(1, summary.getAttempted());
        assertEquals(1, summary.getDelivered());
        assertEquals(0, summary.getFailed());
        assertEquals(0, summary.getRemovedStale());

        ArgumentCaptor<Notification> notificationCaptor = ArgumentCaptor.forClass(Notification.class);
        verify(pushService).send(notificationCaptor.capture(), eq(Encoding.AES128GCM));
        String json = new String(notificationCaptor.getValue().getPayload(), StandardCharsets.UTF_8);
        JsonNode root = objectMapper.readTree(json);
        assertEquals(1, root.get("userId").asInt());
        assertEquals("StudyFlow Test Notification", root.get("title").asString());
        assertEquals("studyflow-test-1", root.get("tag").asString());
        assertEquals("/", root.get("url").asString());
        assertTrue(root.has("startsAt"));
        assertEquals(0, root.get("offsetMinutes").asInt());
    }

    @Test
    void removesStaleSubscriptionOnHttp410() throws Exception {
        PushSubscription sub = createStoredSubscription(81, 1, "https://fcm.googleapis.com/fcm/send/gone", "Asia/Manila");
        when(pushService.send(any(Notification.class), eq(Encoding.AES128GCM)))
                .thenReturn(mockHttpResponse(410));

        PushDeliverySummary summary = webPushService.sendToSubscriptions(List.of(sub), samplePayload());

        assertEquals(1, summary.getAttempted());
        assertEquals(0, summary.getDelivered());
        assertEquals(1, summary.getFailed());
        assertEquals(1, summary.getRemovedStale());
        verify(pushSubscriptionRepository).delete(sub);
    }

    @Test
    void removesStaleSubscriptionOnHttp404() throws Exception {
        PushSubscription sub = createStoredSubscription(82, 1, "https://fcm.googleapis.com/fcm/send/notfound", "Asia/Manila");
        when(pushService.send(any(Notification.class), eq(Encoding.AES128GCM)))
                .thenReturn(mockHttpResponse(404));

        PushDeliverySummary summary = webPushService.sendToSubscriptions(List.of(sub), samplePayload());

        assertEquals(1, summary.getAttempted());
        assertEquals(0, summary.getDelivered());
        assertEquals(1, summary.getFailed());
        assertEquals(1, summary.getRemovedStale());
        verify(pushSubscriptionRepository).delete(sub);
    }

    @Test
    void preservesSubscriptionOnTransientHttp500Failure() throws Exception {
        PushSubscription sub = createStoredSubscription(83, 1, "https://fcm.googleapis.com/fcm/send/temp-err", "Asia/Manila");
        when(pushService.send(any(Notification.class), eq(Encoding.AES128GCM)))
                .thenReturn(mockHttpResponse(500));

        PushDeliverySummary summary = webPushService.sendToSubscriptions(List.of(sub), samplePayload());

        assertEquals(1, summary.getAttempted());
        assertEquals(0, summary.getDelivered());
        assertEquals(1, summary.getFailed());
        assertEquals(0, summary.getRemovedStale());
        verify(pushSubscriptionRepository, never()).delete(any());
    }

    @Test
    void disablesGracefullyWhenVapidConfigIsMissing() {
        WebPushService unconfigured = new WebPushService(
                pushSubscriptionRepository,
                userRepository,
                objectMapper,
                "",
                "",
                "mailto:admin@studyflow.app"
        );

        assertFalse(unconfigured.isConfigured());
        assertEquals("", unconfigured.getVapidPublicKey());

        PushSubscription sub = createStoredSubscription(84, 1, "https://fcm.googleapis.com/fcm/send/any", "Asia/Manila");
        PushDeliverySummary summary = unconfigured.sendToSubscriptions(List.of(sub), samplePayload());
        assertFalse(summary.isPushEnabled());
        assertEquals(0, summary.getAttempted());
        assertEquals(0, summary.getDelivered());
    }

    private PushSubscriptionRequest createRequest(String endpoint, String timezone) {
        PushSubscriptionRequest req = new PushSubscriptionRequest();
        req.setEndpoint(endpoint);
        req.setP256dh(validP256dh);
        req.setAuth(validAuth);
        req.setTimezone(timezone);
        req.setUserAgent("JUnit-Agent");
        return req;
    }

    private PushSubscription createStoredSubscription(int id, int userId, String endpoint, String timezone) {
        PushSubscription sub = new PushSubscription();
        sub.setSubscriptionID(id);
        sub.setUserID(userId);
        sub.setEndpoint(endpoint);
        sub.setP256dh(validP256dh);
        sub.setAuth(validAuth);
        sub.setTimezone(timezone);
        sub.setCreatedAt(LocalDateTime.of(2026, 6, 1, 9, 0));
        sub.setUpdatedAt(LocalDateTime.of(2026, 6, 1, 9, 0));
        return sub;
    }

    private PushNotificationPayload samplePayload() {
        return new PushNotificationPayload(
                10,
                100,
                "CSIT321 — App Dev",
                "Starts in 15 minutes at 9:00 AM",
                "studyflow-reminder-10-2026-06-15",
                "/",
                "2026-06-15T09:00:00+08:00",
                15
        );
    }

    private HttpResponse mockHttpResponse(int statusCode) {
        return new BasicHttpResponse(new BasicStatusLine(HttpVersion.HTTP_1_1, statusCode, ""));
    }
}
