package com.cituccs.studyflow.Controller;

import com.cituccs.studyflow.DTO.PushDeliverySummary;
import com.cituccs.studyflow.DTO.PushSubscriptionRequest;
import com.cituccs.studyflow.Entity.PushSubscription;
import com.cituccs.studyflow.Repository.BlockNoteRepository;
import com.cituccs.studyflow.Repository.ReminderRepository;
import com.cituccs.studyflow.Repository.ScheduleRepository;
import com.cituccs.studyflow.Repository.TimeBlockRepository;
import com.cituccs.studyflow.Security.AuthPrincipal;
import com.cituccs.studyflow.Security.GlobalExceptionHandler;
import com.cituccs.studyflow.Security.OwnershipService;
import com.cituccs.studyflow.Service.ReminderDispatchScheduler;
import com.cituccs.studyflow.Service.WebPushService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.NoSuchElementException;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class PushSubscriptionControllerTest {

    @Mock
    private WebPushService webPushService;

    @Mock
    private ReminderDispatchScheduler reminderDispatchScheduler;

    @Mock
    private ScheduleRepository scheduleRepository;

    @Mock
    private TimeBlockRepository timeBlockRepository;

    @Mock
    private BlockNoteRepository blockNoteRepository;

    @Mock
    private ReminderRepository reminderRepository;

    private OwnershipService ownershipService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        ownershipService = new OwnershipService(
                scheduleRepository, timeBlockRepository, blockNoteRepository, reminderRepository);
        PushSubscriptionController controller = new PushSubscriptionController(
                webPushService,
                reminderDispatchScheduler,
                ownershipService,
                "secret-dispatch-token"
        );
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
        authenticateAs(5);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void authenticateAs(int userId) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        new AuthPrincipal(userId, "user" + userId + "@studyflow.app"), null, List.of())
        );
    }

    @Test
    void returnsVapidPublicKeyWhenConfigured() throws Exception {
        when(webPushService.isConfigured()).thenReturn(true);
        when(webPushService.getVapidPublicKey()).thenReturn("BEl62iUYgUivxIkv69yViEuiBIa");

        mockMvc.perform(get("/api/push/vapid-public-key"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.configured").value(true))
                .andExpect(jsonPath("$.publicKey").value("BEl62iUYgUivxIkv69yViEuiBIa"))
                .andExpect(jsonPath("$.privateKey").doesNotExist());
    }

    @Test
    void returnsServiceUnavailableWhenVapidIsMissing() throws Exception {
        when(webPushService.isConfigured()).thenReturn(false);

        mockMvc.perform(get("/api/push/vapid-public-key"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.configured").value(false));
    }

    @Test
    void createsNewSubscriptionAndReturns201() throws Exception {
        PushSubscription saved = new PushSubscription();
        saved.setSubscriptionID(1);
        saved.setUserID(5);
        saved.setEndpoint("https://fcm.googleapis.com/fcm/send/new");
        saved.setP256dh("p256dh-key");
        saved.setAuth("auth-key");
        saved.setTimezone("Asia/Manila");

        when(webPushService.upsertSubscription(eq(5), any(PushSubscriptionRequest.class)))
                .thenReturn(new WebPushService.UpsertResult(saved, true));

        mockMvc.perform(post("/api/users/5/push-subscriptions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "endpoint": "https://fcm.googleapis.com/fcm/send/new",
                                  "p256dh": "p256dh-key",
                                  "auth": "auth-key",
                                  "timezone": "Asia/Manila"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.subscriptionID").value(1))
                .andExpect(jsonPath("$.userID").value(5))
                .andExpect(jsonPath("$.timezone").value("Asia/Manila"));
    }

    @Test
    void upsertsExistingSubscriptionAndReturns200() throws Exception {
        PushSubscription updated = new PushSubscription();
        updated.setSubscriptionID(2);
        updated.setUserID(5);
        updated.setEndpoint("https://fcm.googleapis.com/fcm/send/existing");

        when(webPushService.upsertSubscription(eq(5), any(PushSubscriptionRequest.class)))
                .thenReturn(new WebPushService.UpsertResult(updated, false));

        mockMvc.perform(post("/api/users/5/push-subscriptions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "endpoint": "https://fcm.googleapis.com/fcm/send/existing",
                                  "p256dh": "p256dh-key",
                                  "auth": "auth-key"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subscriptionID").value(2));
    }

    @Test
    void returnsConflictWhenEndpointBelongsToAnotherUser() throws Exception {
        when(webPushService.upsertSubscription(eq(5), any(PushSubscriptionRequest.class)))
                .thenThrow(new WebPushService.SubscriptionOwnershipException("Belongs to another user"));

        mockMvc.perform(post("/api/users/5/push-subscriptions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "endpoint": "https://fcm.googleapis.com/fcm/send/taken",
                                  "p256dh": "p256dh-key",
                                  "auth": "auth-key"
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").exists());
    }

    @Test
    void deletesOwnSubscriptionAndReturns204() throws Exception {
        when(webPushService.deleteSubscription(5, "https://fcm.googleapis.com/fcm/send/mine"))
                .thenReturn(WebPushService.DeleteStatus.DELETED);

        mockMvc.perform(delete("/api/users/5/push-subscriptions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"endpoint\": \"https://fcm.googleapis.com/fcm/send/mine\"}"))
                .andExpect(status().isNoContent());
    }

    @Test
    void rejectsDeletingAnotherUsersSubscriptionWith403() throws Exception {
        when(webPushService.deleteSubscription(5, "https://fcm.googleapis.com/fcm/send/other"))
                .thenReturn(WebPushService.DeleteStatus.FORBIDDEN);

        mockMvc.perform(delete("/api/users/5/push-subscriptions")
                        .param("endpoint", "https://fcm.googleapis.com/fcm/send/other"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").exists());
    }

    @Test
    void sendsTestNotificationWhenConfigured() throws Exception {
        when(webPushService.isConfigured()).thenReturn(true);
        when(webPushService.sendTestNotification(5))
                .thenReturn(new PushDeliverySummary(1, 1, 0, 0, true));

        mockMvc.perform(post("/api/users/5/push-subscriptions/test"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.delivered").value(1))
                .andExpect(jsonPath("$.pushEnabled").value(true));
    }

    @Test
    void rejectsTestNotificationWhenVapidMissing() throws Exception {
        when(webPushService.isConfigured()).thenReturn(false);

        mockMvc.perform(post("/api/users/5/push-subscriptions/test"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.pushEnabled").value(false));
        verify(webPushService, never()).sendTestNotification(anyInt());
    }

    @Test
    void returns404ForTestNotificationWhenUserNotFound() throws Exception {
        authenticateAs(999);
        when(webPushService.isConfigured()).thenReturn(true);
        when(webPushService.sendTestNotification(999)).thenThrow(new NoSuchElementException("User not found"));

        mockMvc.perform(post("/api/users/999/push-subscriptions/test"))
                .andExpect(status().isNotFound());
    }

    @Test
    void rejectsPushOperationsForAnotherUserWith403() throws Exception {
        authenticateAs(5);

        mockMvc.perform(post("/api/users/999/push-subscriptions/test"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").exists());

        verify(webPushService, never()).sendTestNotification(anyInt());
    }

    @Test
    void rejectsInternalDispatchWhenConfiguredTokenIsEmpty() throws Exception {
        PushSubscriptionController controllerWithEmptyToken = new PushSubscriptionController(
                webPushService,
                reminderDispatchScheduler,
                ownershipService,
                ""
        );
        MockMvc emptyTokenMvc = MockMvcBuilders.standaloneSetup(controllerWithEmptyToken)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        emptyTokenMvc.perform(post("/api/internal/reminders/dispatch")
                        .header("X-Dispatch-Token", ""))
                .andExpect(status().isForbidden());

        emptyTokenMvc.perform(post("/api/internal/reminders/dispatch")
                        .header("X-Dispatch-Token", "anything"))
                .andExpect(status().isForbidden());

        verify(reminderDispatchScheduler, never()).dispatchDueReminders();
    }

    @Test
    void rejectsInternalDispatchWhenTokenIsMissingOrInvalid() throws Exception {
        mockMvc.perform(post("/api/internal/reminders/dispatch"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/internal/reminders/dispatch")
                        .header("X-Dispatch-Token", "wrong-token"))
                .andExpect(status().isUnauthorized());

        verify(reminderDispatchScheduler, never()).dispatchDueReminders();
    }

    @Test
    void allowsInternalDispatchWithValidToken() throws Exception {
        when(reminderDispatchScheduler.dispatchDueReminders())
                .thenReturn(new ReminderDispatchScheduler.DispatchReport(3, 1, 0, 2, true));

        mockMvc.perform(post("/api/internal/reminders/dispatch")
                        .header("X-Dispatch-Token", "secret-dispatch-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.evaluated").value(3))
                .andExpect(jsonPath("$.dispatched").value(1))
                .andExpect(jsonPath("$.skipped").value(2));
    }
}
