package com.cituccs.studyflow.Service;

import com.cituccs.studyflow.Entity.PasswordResetToken;
import com.cituccs.studyflow.Entity.User;
import com.cituccs.studyflow.Repository.PasswordResetTokenRepository;
import com.cituccs.studyflow.Repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PasswordResetServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordResetTokenRepository tokenRepository;

    @Mock
    private EmailService emailService;

    private PasswordEncoder passwordEncoder;
    private Clock fixedClock;
    private PasswordResetService service;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder(4);
        fixedClock = Clock.fixed(Instant.parse("2026-06-15T10:00:00Z"), ZoneOffset.UTC);
        service = new PasswordResetService(
                userRepository, tokenRepository, passwordEncoder, emailService, 15, fixedClock);
    }

    @Test
    void requestPasswordResetStoresHashedCodeAndEmailsRawCode() {
        User user = makeUser(7, "student@cit.edu", "Juan");
        PasswordResetToken older = new PasswordResetToken();
        older.setTokenID(1);
        older.setUserID(7);

        when(userRepository.findByEmailIgnoreCase("student@cit.edu")).thenReturn(Optional.of(user));
        when(tokenRepository.findByUserIDAndUsedAtIsNull(7)).thenReturn(List.of(older));

        service.requestPasswordReset("  STUDENT@cit.edu ");

        // Older unused token must be invalidated
        assertNotNull(older.getUsedAt());
        verify(tokenRepository).saveAll(List.of(older));

        // Capture emailed raw code and stored DB token
        ArgumentCaptor<String> codeCaptor = ArgumentCaptor.forClass(String.class);
        verify(emailService).sendPasswordResetCode(eq("student@cit.edu"), eq("Juan"), codeCaptor.capture(), eq(15));
        String sentCode = codeCaptor.getValue();
        assertTrue(sentCode.matches("^\\d{6}$"), "Code must be exactly 6 digits");

        ArgumentCaptor<PasswordResetToken> tokenCaptor = ArgumentCaptor.forClass(PasswordResetToken.class);
        verify(tokenRepository).save(tokenCaptor.capture());
        PasswordResetToken saved = tokenCaptor.getValue();

        assertEquals(7, saved.getUserID());
        assertNotEquals(sentCode, saved.getCodeHash(), "Never store raw code in DB");
        assertEquals(PasswordResetToken.hashCode(sentCode), saved.getCodeHash());
        assertEquals(LocalDateTime.of(2026, 6, 15, 10, 15), saved.getExpiresAt());
    }

    @Test
    void requestPasswordResetSilentlyIgnoresUnknownEmail() {
        when(userRepository.findByEmailIgnoreCase("nobody@cit.edu")).thenReturn(Optional.empty());

        assertDoesNotThrow(() -> service.requestPasswordReset("nobody@cit.edu"));

        verify(tokenRepository, never()).save(any());
        verify(emailService, never()).sendPasswordResetCode(any(), any(), any(), anyInt());
    }

    @Test
    void resetPasswordSucceedsWithValidCodeAndMarksTokenUsed() {
        User user = makeUser(7, "student@cit.edu", "Juan");
        user.setPasswordHash(passwordEncoder.encode("oldPassword"));

        PasswordResetToken token = new PasswordResetToken();
        token.setTokenID(10);
        token.setUserID(7);
        token.setCodeHash(PasswordResetToken.hashCode("482913"));
        token.setCreatedAt(LocalDateTime.of(2026, 6, 15, 9, 55));
        token.setExpiresAt(LocalDateTime.of(2026, 6, 15, 10, 10));
        token.setAttemptCount(0);

        when(userRepository.findByEmailIgnoreCase("student@cit.edu")).thenReturn(Optional.of(user));
        when(tokenRepository.findTopByUserIDAndUsedAtIsNullOrderByCreatedAtDesc(7)).thenReturn(Optional.of(token));

        service.resetPassword("student@cit.edu", "482913", "brandNewPass!");

        assertTrue(passwordEncoder.matches("brandNewPass!", user.getPasswordHash()));
        assertNotNull(token.getUsedAt());
        verify(userRepository).save(user);
        verify(tokenRepository).save(token);
    }

    @Test
    void resetPasswordRejectsExpiredCode() {
        User user = makeUser(7, "student@cit.edu", "Juan");
        PasswordResetToken expired = new PasswordResetToken();
        expired.setUserID(7);
        expired.setCodeHash(PasswordResetToken.hashCode("123456"));
        expired.setExpiresAt(LocalDateTime.of(2026, 6, 15, 9, 59)); // 1 minute in the past

        when(userRepository.findByEmailIgnoreCase("student@cit.edu")).thenReturn(Optional.of(user));
        when(tokenRepository.findTopByUserIDAndUsedAtIsNullOrderByCreatedAtDesc(7)).thenReturn(Optional.of(expired));

        assertThrows(IllegalArgumentException.class,
                () -> service.resetPassword("student@cit.edu", "123456", "newPassword123"));

        verify(userRepository, never()).save(any());
        assertNotNull(expired.getUsedAt());
    }

    @Test
    void resetPasswordIncrementsAttemptCountAndLocksOutAtMaxAttempts() {
        User user = makeUser(7, "student@cit.edu", "Juan");
        PasswordResetToken token = new PasswordResetToken();
        token.setUserID(7);
        token.setCodeHash(PasswordResetToken.hashCode("999999"));
        token.setExpiresAt(LocalDateTime.of(2026, 6, 15, 10, 15));
        token.setAttemptCount(PasswordResetService.MAX_ATTEMPTS - 1); // 4 prior failures

        when(userRepository.findByEmailIgnoreCase("student@cit.edu")).thenReturn(Optional.of(user));
        when(tokenRepository.findTopByUserIDAndUsedAtIsNullOrderByCreatedAtDesc(7)).thenReturn(Optional.of(token));

        // 5th wrong guess must increment attemptCount to 5 AND lock the token (usedAt != null)
        assertThrows(IllegalArgumentException.class,
                () -> service.resetPassword("student@cit.edu", "000000", "newPassword123"));

        assertEquals(PasswordResetService.MAX_ATTEMPTS, token.getAttemptCount());
        assertNotNull(token.getUsedAt());
        verify(tokenRepository).save(token);
        verify(userRepository, never()).save(any());
    }

    private User makeUser(int id, String email, String fullName) {
        User u = new User();
        u.setUserID(id);
        u.setEmail(email);
        u.setFullName(fullName);
        return u;
    }
}
