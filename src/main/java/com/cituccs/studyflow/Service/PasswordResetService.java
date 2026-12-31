package com.cituccs.studyflow.Service;

import com.cituccs.studyflow.Entity.PasswordResetToken;
import com.cituccs.studyflow.Entity.User;
import com.cituccs.studyflow.Repository.PasswordResetTokenRepository;
import com.cituccs.studyflow.Repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Core business & security logic for self-service password resets.
 */
@Service
public class PasswordResetService {

    public static final int MAX_ATTEMPTS = 5;
    private static final int MIN_PASSWORD_LENGTH = 6;
    private static final int MAX_PASSWORD_BYTES = 72;

    private final UserRepository userRepository;
    private final PasswordResetTokenRepository tokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailService emailService;
    private final int expirationMinutes;
    private final Clock clock;
    private final SecureRandom secureRandom = new SecureRandom();

    @Autowired
    public PasswordResetService(
            UserRepository userRepository,
            PasswordResetTokenRepository tokenRepository,
            PasswordEncoder passwordEncoder,
            EmailService emailService,
            @Value("${studyflow.security.password-reset.expiration-minutes:15}") int expirationMinutes) {
        this(userRepository, tokenRepository, passwordEncoder, emailService, expirationMinutes, Clock.systemUTC());
    }

    // Package-private constructor so unit tests can inject a fixed Clock.
    PasswordResetService(UserRepository userRepository,
                         PasswordResetTokenRepository tokenRepository,
                         PasswordEncoder passwordEncoder,
                         EmailService emailService,
                         int expirationMinutes,
                         Clock clock) {
        this.userRepository = userRepository;
        this.tokenRepository = tokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.emailService = emailService;
        this.expirationMinutes = Math.max(1, expirationMinutes);
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    /**
     * Generates a cryptographically random 6-digit code ("000000" to "999999").
     */
    String generateSixDigitCode() {
        int value = secureRandom.nextInt(1_000_000);
        return String.format("%06d", value);
    }

    /**
     * Starts a password reset for the given email.
     * Silently returns when the email does not exist (anti-enumeration), invalidates older unused
     * tokens, stores only a SHA-256 hash of the 6-digit code, and emails the raw code.
     */
    @Transactional
    public void requestPasswordReset(String rawEmail) {
        if (rawEmail == null || rawEmail.isBlank()) {
            return;
        }
        String normalizedEmail = rawEmail.trim().toLowerCase(Locale.ENGLISH);
        Optional<User> userOpt = userRepository.findByEmailIgnoreCase(normalizedEmail);
        if (userOpt.isEmpty()) {
            return;
        }

        LocalDateTime now = LocalDateTime.now(clock);
        User user = userOpt.get();
        List<PasswordResetToken> oldTokens = tokenRepository.findByUserIDAndUsedAtIsNull(user.getUserID());
        if (!oldTokens.isEmpty()) {
            for (PasswordResetToken old : oldTokens) {
                old.setUsedAt(now);
            }
            tokenRepository.saveAll(oldTokens);
        }

        String code = generateSixDigitCode();
        PasswordResetToken token = new PasswordResetToken();
        token.setUserID(user.getUserID());
        token.setCodeHash(PasswordResetToken.hashCode(code));
        token.setCreatedAt(now);
        token.setExpiresAt(now.plusMinutes(expirationMinutes));
        token.setAttemptCount(0);
        tokenRepository.save(token);

        emailService.sendPasswordResetCode(user.getEmail(), user.getFullName(), code, expirationMinutes);
    }

    /**
     * Verifies the 6-digit code (with expiry, constant-time hash comparison, and 5-attempt lockout)
     * and replaces the user's password with a fresh BCrypt hash.
     *
     * noRollbackFor = IllegalArgumentException.class ensures attemptCount increments persist in MySQL
     * when a wrong code throws IllegalArgumentException.
     */
    @Transactional(noRollbackFor = IllegalArgumentException.class)
    public void resetPassword(String rawEmail, String rawCode, String newPassword) {
        if (rawEmail == null || rawEmail.isBlank()
                || rawCode == null || rawCode.isBlank()
                || newPassword == null || newPassword.isBlank()) {
            throw new IllegalArgumentException("Email, reset code, and new password are required.");
        }
        if (newPassword.length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalArgumentException("Password must be at least " + MIN_PASSWORD_LENGTH + " characters.");
        }
        if (newPassword.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new IllegalArgumentException("Password must be 72 bytes or fewer.");
        }

        String normalizedEmail = rawEmail.trim().toLowerCase(Locale.ENGLISH);
        User user = userRepository.findByEmailIgnoreCase(normalizedEmail)
                .orElseThrow(() -> new IllegalArgumentException("Invalid or expired reset code."));

        PasswordResetToken token = tokenRepository
                .findTopByUserIDAndUsedAtIsNullOrderByCreatedAtDesc(user.getUserID())
                .orElseThrow(() -> new IllegalArgumentException("Invalid or expired reset code."));

        LocalDateTime now = LocalDateTime.now(clock);
        if (now.isAfter(token.getExpiresAt()) || token.getAttemptCount() >= MAX_ATTEMPTS) {
            token.setUsedAt(now);
            tokenRepository.save(token);
            throw new IllegalArgumentException("Reset code has expired. Please request a new one.");
        }

        String providedHash = PasswordResetToken.hashCode(rawCode.trim());
        boolean matches = MessageDigest.isEqual(
                providedHash.getBytes(StandardCharsets.UTF_8),
                token.getCodeHash().getBytes(StandardCharsets.UTF_8)
        );
        if (!matches) {
            int nextAttempts = token.getAttemptCount() + 1;
            token.setAttemptCount(nextAttempts);
            if (nextAttempts >= MAX_ATTEMPTS) {
                token.setUsedAt(now);
            }
            tokenRepository.save(token);
            throw new IllegalArgumentException("Invalid or expired reset code.");
        }

        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setEmailVerified(true);
        if (user.getGoogleSub() != null && !user.getGoogleSub().isBlank()) {
            user.setAuthProvider("BOTH");
        }
        userRepository.save(user);

        token.setUsedAt(now);
        tokenRepository.save(token);
    }
}
