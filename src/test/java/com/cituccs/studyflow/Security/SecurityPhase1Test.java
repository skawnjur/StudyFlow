package com.cituccs.studyflow.Security;

import com.cituccs.studyflow.Controller.ScheduleController;
import com.cituccs.studyflow.Controller.TimeBlockController;
import com.cituccs.studyflow.Controller.UserController;
import com.cituccs.studyflow.DTO.RegisterRequest;
import com.cituccs.studyflow.Entity.BlockNote;
import com.cituccs.studyflow.Entity.Reminder;
import com.cituccs.studyflow.Entity.Schedule;
import com.cituccs.studyflow.Entity.TimeBlock;
import com.cituccs.studyflow.Entity.User;
import com.cituccs.studyflow.Repository.BlockNoteRepository;
import com.cituccs.studyflow.Repository.ReminderRepository;
import com.cituccs.studyflow.Repository.ScheduleRepository;
import com.cituccs.studyflow.Repository.TimeBlockRepository;
import com.cituccs.studyflow.Repository.UserRepository;
import com.cituccs.studyflow.Service.GoogleAuthService;
import com.cituccs.studyflow.Service.PasswordResetService;
import com.cituccs.studyflow.Service.ReminderService;
import com.cituccs.studyflow.Service.ScheduleService;
import com.cituccs.studyflow.Service.TimeBlockService;
import com.cituccs.studyflow.Service.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class SecurityPhase1Test {

    private static final String TEST_SECRET = "studyflow-test-jwt-secret-key-at-least-32-bytes!";

    @Mock
    private UserRepository userRepository;

    @Mock
    private ScheduleRepository scheduleRepository;

    @Mock
    private TimeBlockRepository timeBlockRepository;

    @Mock
    private BlockNoteRepository blockNoteRepository;

    @Mock
    private ReminderRepository reminderRepository;

    @Mock
    private ScheduleService scheduleService;

    @Mock
    private TimeBlockService timeBlockService;

    @Mock
    private ReminderService reminderService;

    private ObjectMapper objectMapper;
    private PasswordEncoder passwordEncoder;
    private JwtService jwtService;
    private UserService userService;
    private OwnershipService ownershipService;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        passwordEncoder = new BCryptPasswordEncoder(4); // fast strength for unit tests
        jwtService = new JwtService(objectMapper, TEST_SECRET, 24, Clock.fixed(Instant.parse("2026-06-15T00:00:00Z"), ZoneOffset.UTC));
        userService = new UserService(userRepository, passwordEncoder);
        ownershipService = new OwnershipService(
                scheduleRepository, timeBlockRepository, blockNoteRepository, reminderRepository);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    // --- JWT TESTS ---

    @Test
    void jwtRoundTripSucceedsAndRejectsTamperedExpiredOrAlgNoneTokens() {
        String token = jwtService.generateToken(7, "student@cit.edu");
        Optional<AuthPrincipal> parsed = jwtService.verifyToken(token);

        assertTrue(parsed.isPresent());
        assertEquals(7, parsed.get().userId());
        assertEquals("student@cit.edu", parsed.get().email());

        // Tampered payload must fail signature verification
        String[] parts = token.split("\\.");
        String forgedPayload = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"sub\":\"1\",\"email\":\"victim@cit.edu\",\"iat\":1781481600,\"exp\":1781568000}"
                        .getBytes(StandardCharsets.UTF_8));
        assertTrue(jwtService.verifyToken(parts[0] + "." + forgedPayload + "." + parts[2]).isEmpty());

        // alg: none token must be rejected
        String noneHeader = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"alg\":\"none\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        assertTrue(jwtService.verifyToken(noneHeader + "." + parts[1] + ".").isEmpty());

        // Expired token must be rejected
        JwtService futureClockJwt = new JwtService(
                objectMapper, TEST_SECRET, 24, Clock.fixed(Instant.parse("2026-06-17T00:00:00Z"), ZoneOffset.UTC));
        assertTrue(futureClockJwt.verifyToken(token).isEmpty());

        // Short secret must fail fast
        assertThrows(IllegalStateException.class, () -> new JwtService(objectMapper, "too-short", 24, Clock.systemUTC(), false));

        // Blank secret must fail fast when prod profile is active
        assertThrows(IllegalStateException.class, () -> new JwtService(objectMapper, "", 24, Clock.systemUTC(), true));
    }

    // --- PASSWORD HASHING & LEGACY MIGRATION TESTS ---

    @Test
    void registerHashesPasswordWithBcryptAndNormalizesEmail() {
        RegisterRequest req = new RegisterRequest();
        req.setFullName("  Juan Dela Cruz ");
        req.setEmail("  Student@CIT.EDU ");
        req.setPassword("secret123");

        when(userRepository.findByEmailIgnoreCase("student@cit.edu")).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setUserID(12);
            return u;
        });

        Optional<User> created = userService.register(req);

        assertTrue(created.isPresent());
        ArgumentCaptor<User> savedCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(savedCaptor.capture());

        User saved = savedCaptor.getValue();
        assertEquals("student@cit.edu", saved.getEmail());
        assertEquals("Juan Dela Cruz", saved.getFullName());
        assertNotEquals("secret123", saved.getPasswordHash());
        assertTrue(saved.getPasswordHash().startsWith("$2"));
        assertTrue(passwordEncoder.matches("secret123", saved.getPasswordHash()));
    }

    @Test
    void registerRejectsShortPasswordsAndInvalidEmails() {
        RegisterRequest shortPw = new RegisterRequest();
        shortPw.setEmail("valid@cit.edu");
        shortPw.setPassword("12345");
        assertThrows(IllegalArgumentException.class, () -> userService.register(shortPw));

        RegisterRequest badEmail = new RegisterRequest();
        badEmail.setEmail("not-an-email");
        badEmail.setPassword("validpass123");
        assertThrows(IllegalArgumentException.class, () -> userService.register(badEmail));
    }

    @Test
    void loginRejectsLegacyPlaintextByDefaultAndUpgradesOnlyWhenExplicitlyEnabled() {
        User legacy = new User();
        legacy.setUserID(3);
        legacy.setEmail("legacy@cit.edu");
        legacy.setPasswordHash("oldplaintext");

        when(userRepository.findByEmailIgnoreCase("legacy@cit.edu")).thenReturn(Optional.of(legacy));

        // Default production-safe behavior: plaintext passwords are rejected
        assertTrue(userService.login("legacy@cit.edu", "oldplaintext").isEmpty());
        verify(userRepository, never()).save(any());

        // When explicitly enabled for local dev migration, matching plaintext upgrades to BCrypt
        UserService devMigrationService = new UserService(userRepository, passwordEncoder, true);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        assertTrue(devMigrationService.login("legacy@cit.edu", "wrong").isEmpty());
        Optional<User> loggedIn = devMigrationService.login("LEGACY@cit.edu", "oldplaintext");
        assertTrue(loggedIn.isPresent());
        assertTrue(loggedIn.get().getPasswordHash().startsWith("$2"));
        assertTrue(passwordEncoder.matches("oldplaintext", loggedIn.get().getPasswordHash()));
        verify(userRepository, times(1)).save(legacy);
    }

    // --- MASS ASSIGNMENT PROTECTION TEST ---

    @Test
    void registerEndpointIgnoresCallerSuppliedUserIdAndReturnsJwt() throws Exception {
        MockMvc userMvc = MockMvcBuilders.standaloneSetup(
                        new UserController(userService, jwtService, mock(PasswordResetService.class), mock(GoogleAuthService.class)))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        when(userRepository.findByEmailIgnoreCase("attacker@example.com")).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            // Critical check: entity passed to JPA save() MUST have userID == 0 (INSERT, never MERGE onto user 1)
            assertEquals(0, u.getUserID());
            u.setUserID(99);
            return u;
        });

        userMvc.perform(post("/api/users/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userID": 1,
                                  "fullName": "Attacker",
                                  "email": "attacker@example.com",
                                  "password": "password123"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.user.userID").value(99))
                .andExpect(jsonPath("$.user.passwordHash").doesNotExist());
    }

    // --- IDOR & AUTHENTICATION TESTS ---

    @Test
    void blocksCrossUserAccessToSchedulesBlocksNotesAndRemindersWith403() throws Exception {
        User user1 = new User();
        user1.setUserID(1);

        Schedule user1Schedule = new Schedule();
        user1Schedule.setScheduleID(10);
        user1Schedule.setUser(user1);

        TimeBlock user1Block = new TimeBlock();
        user1Block.setBlockID(100);
        user1Block.setScheduleID(10);

        BlockNote user1Note = new BlockNote();
        user1Note.setNoteID(200);
        user1Note.setBlockID(100);

        Reminder user1Reminder = new Reminder();
        user1Reminder.setReminderID(300);
        user1Reminder.setBlockID(100);

        when(scheduleRepository.findById(10)).thenReturn(Optional.of(user1Schedule));
        when(timeBlockRepository.findById(100)).thenReturn(Optional.of(user1Block));
        when(blockNoteRepository.findById(200)).thenReturn(Optional.of(user1Note));
        when(reminderRepository.findById(300)).thenReturn(Optional.of(user1Reminder));

        MockMvc scheduleMvc = MockMvcBuilders.standaloneSetup(new ScheduleController(scheduleService, ownershipService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
        MockMvc blockMvc = MockMvcBuilders.standaloneSetup(
                        new TimeBlockController(timeBlockService, reminderService, ownershipService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        // Authenticate as User #2 trying to access User #1's resources
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(new AuthPrincipal(2, "user2@cit.edu"), null, List.of()));

        scheduleMvc.perform(get("/api/users/1/schedules"))
                .andExpect(status().isForbidden());
        scheduleMvc.perform(delete("/api/schedules/10"))
                .andExpect(status().isForbidden());

        blockMvc.perform(get("/api/schedules/10/blocks"))
                .andExpect(status().isForbidden());
        blockMvc.perform(delete("/api/blocks/100"))
                .andExpect(status().isForbidden());
        blockMvc.perform(put("/api/notes/200/toggle"))
                .andExpect(status().isForbidden());
        blockMvc.perform(delete("/api/reminders/300"))
                .andExpect(status().isForbidden());

        verify(scheduleService, never()).deleteSchedule(anyInt());
        verify(timeBlockService, never()).deleteBlock(anyInt());
        verify(timeBlockService, never()).toggleNote(anyInt());
        verify(reminderService, never()).deleteReminder(anyInt());
    }

    @Test
    void rejectsUnauthenticatedRequestsWith401() throws Exception {
        SecurityContextHolder.clearContext();
        MockMvc scheduleMvc = MockMvcBuilders.standaloneSetup(new ScheduleController(scheduleService, ownershipService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        scheduleMvc.perform(get("/api/users/1/schedules"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Authentication required"));
    }
}
