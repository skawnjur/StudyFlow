package com.cituccs.studyflow.Service;

import com.cituccs.studyflow.DTO.GoogleLoginRequest;
import com.cituccs.studyflow.Entity.User;
import com.cituccs.studyflow.Repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class GoogleAuthServiceTest {

    private static final String TEST_CLIENT_ID = "123456-test.apps.googleusercontent.com";

    @Mock
    private UserRepository userRepository;

    @Test
    void createsNewGoogleUserWithUnusablePasswordSentinel() {
        GoogleAuthService service = new GoogleAuthService(
                userRepository,
                TEST_CLIENT_ID,
                req -> new GoogleAuthService.GoogleProfile("google-sub-1", "Juan@gmail.com", true, "Juan Dela Cruz")
        );

        when(userRepository.findByGoogleSub("google-sub-1")).thenReturn(Optional.empty());
        when(userRepository.findByEmailIgnoreCase("juan@gmail.com")).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setUserID(42);
            return u;
        });

        GoogleLoginRequest request = new GoogleLoginRequest();
        request.setCredential("fake-id-token");

        User created = service.authenticate(request);

        assertEquals(42, created.getUserID());
        assertEquals("juan@gmail.com", created.getEmail());
        assertEquals("Juan Dela Cruz", created.getFullName());
        assertEquals("google-sub-1", created.getGoogleSub());
        assertEquals("GOOGLE", created.getAuthProvider());
        assertEquals(User.UNUSABLE_PASSWORD_SENTINEL, created.getPasswordHash());
        assertFalse(created.hasUsablePassword());

        // Confirm password login is rejected even if someone submits the sentinel string!
        UserService userService = new UserService(userRepository, new BCryptPasswordEncoder(4));
        when(userRepository.findByEmailIgnoreCase("juan@gmail.com")).thenReturn(Optional.of(created));
        assertTrue(userService.login("juan@gmail.com", User.UNUSABLE_PASSWORD_SENTINEL).isEmpty());
    }

    @Test
    void autoLinksExistingVerifiedLocalAccountAndPreservesPassword() {
        User existingLocal = new User();
        existingLocal.setUserID(9);
        existingLocal.setEmail("juan@gmail.com");
        existingLocal.setFullName("Juan");
        existingLocal.setPasswordHash(new BCryptPasswordEncoder(4).encode("myPassword123"));
        existingLocal.setAuthProvider("LOCAL");
        existingLocal.setEmailVerified(true);

        GoogleAuthService service = new GoogleAuthService(
                userRepository,
                TEST_CLIENT_ID,
                req -> new GoogleAuthService.GoogleProfile("google-sub-9", "JUAN@gmail.com", true, "Juan Dela Cruz")
        );

        when(userRepository.findByGoogleSub("google-sub-9")).thenReturn(Optional.empty());
        when(userRepository.findByEmailIgnoreCase("juan@gmail.com")).thenReturn(Optional.of(existingLocal));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        GoogleLoginRequest request = new GoogleLoginRequest();
        request.setAccessToken("fake-access-token");

        User linked = service.authenticate(request);

        assertEquals(9, linked.getUserID());
        assertEquals("google-sub-9", linked.getGoogleSub());
        assertEquals("BOTH", linked.getAuthProvider());
        assertTrue(linked.isEmailVerified());
        assertTrue(linked.hasUsablePassword());

        ArgumentCaptor<User> savedCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(savedCaptor.capture());
        assertEquals("google-sub-9", savedCaptor.getValue().getGoogleSub());
    }

    @Test
    void wipesUnverifiedLocalPasswordOnGoogleLinkToPreventPreAccountTakeover() {
        User preRegistered = new User();
        preRegistered.setUserID(15);
        preRegistered.setEmail("victim@gmail.com");
        preRegistered.setFullName("Attacker Name");
        preRegistered.setPasswordHash(new BCryptPasswordEncoder(4).encode("attackerPass123"));
        preRegistered.setAuthProvider("LOCAL");
        preRegistered.setEmailVerified(false);

        GoogleAuthService service = new GoogleAuthService(
                userRepository,
                TEST_CLIENT_ID,
                req -> new GoogleAuthService.GoogleProfile("victim-google-sub", "victim@gmail.com", true, "Real Victim")
        );

        when(userRepository.findByGoogleSub("victim-google-sub")).thenReturn(Optional.empty());
        when(userRepository.findByEmailIgnoreCase("victim@gmail.com")).thenReturn(Optional.of(preRegistered));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        GoogleLoginRequest request = new GoogleLoginRequest();
        request.setCredential("valid-google-id-token");

        User linked = service.authenticate(request);

        assertEquals("victim-google-sub", linked.getGoogleSub());
        assertEquals("GOOGLE", linked.getAuthProvider());
        assertTrue(linked.isEmailVerified());
        assertEquals(User.UNUSABLE_PASSWORD_SENTINEL, linked.getPasswordHash());
        assertFalse(linked.hasUsablePassword());
    }

    @Test
    void rejectsUnverifiedGoogleEmailAndConflictingSub() {
        GoogleAuthService unverifiedService = new GoogleAuthService(
                userRepository,
                TEST_CLIENT_ID,
                req -> new GoogleAuthService.GoogleProfile("sub-x", "unverified@gmail.com", false, "Test")
        );

        GoogleLoginRequest req = new GoogleLoginRequest();
        req.setCredential("tok");

        assertThrows(IllegalArgumentException.class, () -> unverifiedService.authenticate(req));
        verify(userRepository, never()).save(any());

        // Existing user linked to a DIFFERENT googleSub must be rejected
        User existingOther = new User();
        existingOther.setUserID(3);
        existingOther.setEmail("same@gmail.com");
        existingOther.setGoogleSub("original-google-sub");

        GoogleAuthService conflictService = new GoogleAuthService(
                userRepository,
                TEST_CLIENT_ID,
                r -> new GoogleAuthService.GoogleProfile("different-google-sub", "same@gmail.com", true, "Other")
        );

        when(userRepository.findByGoogleSub("different-google-sub")).thenReturn(Optional.empty());
        when(userRepository.findByEmailIgnoreCase("same@gmail.com")).thenReturn(Optional.of(existingOther));

        assertThrows(IllegalArgumentException.class, () -> conflictService.authenticate(req));
        verify(userRepository, never()).save(any());
    }

    @Test
    void failsCleanlyWhenGoogleClientIdIsNotConfigured() {
        GoogleAuthService unconfigured = new GoogleAuthService(userRepository, "", r -> null);
        GoogleLoginRequest req = new GoogleLoginRequest();
        req.setCredential("tok");

        assertThrows(IllegalStateException.class, () -> unconfigured.authenticate(req));
    }
}
