package com.cituccs.studyflow.Service;

import com.cituccs.studyflow.DTO.LoginRequest;
import com.cituccs.studyflow.DTO.RegisterRequest;
import com.cituccs.studyflow.Entity.User;
import com.cituccs.studyflow.Repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

@Service
public class UserService {

    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final int MIN_PASSWORD_LENGTH = 6;
    private static final int MAX_PASSWORD_BYTES = 72; // BCrypt silently truncates inputs longer than 72 bytes

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final boolean allowLegacyPlaintext;

    @Autowired
    public UserService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            @Value("${studyflow.security.allow-legacy-plaintext:false}") boolean allowLegacyPlaintext) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.allowLegacyPlaintext = allowLegacyPlaintext;
    }

    public UserService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this(userRepository, passwordEncoder, false);
    }

    // Register a new user with BCrypt password hashing; rejects invalid input and returns empty Optional if email exists.
    public Optional<User> register(RegisterRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Registration details are required");
        }
        String rawEmail = request.getEmail() != null ? request.getEmail().trim() : "";
        String rawPassword = request.getPassword();
        String fullName = request.getFullName() != null ? request.getFullName().trim() : "";

        if (rawEmail.isEmpty() || rawPassword == null || rawPassword.isBlank()) {
            throw new IllegalArgumentException("Email and password are required");
        }
        if (!EMAIL_PATTERN.matcher(rawEmail).matches()) {
            throw new IllegalArgumentException("Please enter a valid email address");
        }
        if (rawPassword.length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalArgumentException("Password must be at least " + MIN_PASSWORD_LENGTH + " characters");
        }
        if (rawPassword.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new IllegalArgumentException("Password must be 72 bytes or fewer");
        }

        String normalizedEmail = rawEmail.toLowerCase(Locale.ENGLISH);
        if (userRepository.findByEmailIgnoreCase(normalizedEmail).isPresent()) {
            return Optional.empty();
        }

        // Always construct a brand-new User entity so callers can never pass an existing userID to overwrite an account.
        User newUser = new User();
        newUser.setEmail(normalizedEmail);
        newUser.setFullName(fullName);
        newUser.setEmailVerified(false);
        newUser.setPasswordHash(passwordEncoder.encode(rawPassword));
        return Optional.of(userRepository.save(newUser));
    }

    // Verify login credentials using BCrypt; transparently upgrades legacy plaintext dev passwords on first match.
    public Optional<User> login(LoginRequest request) {
        if (request == null) {
            return Optional.empty();
        }
        return login(request.getEmail(), request.getPassword());
    }

    public Optional<User> login(String email, String rawPassword) {
        if (email == null || email.isBlank() || rawPassword == null || rawPassword.isBlank()) {
            return Optional.empty();
        }

        String normalizedEmail = email.trim().toLowerCase(Locale.ENGLISH);
        Optional<User> userOpt = userRepository.findByEmailIgnoreCase(normalizedEmail);
        if (userOpt.isEmpty()) {
            return Optional.empty();
        }

        User user = userOpt.get();
        String storedHash = user.getPasswordHash();
        if (!user.hasUsablePassword()) {
            return Optional.empty();
        }

        if (isBcryptHash(storedHash)) {
            return passwordEncoder.matches(rawPassword, storedHash)
                    ? Optional.of(user)
                    : Optional.empty();
        }

        // Legacy plaintext dev migration is disabled by default (enable only in dev via ALLOW_LEGACY_PLAINTEXT=true).
        if (!allowLegacyPlaintext) {
            return Optional.empty();
        }

        boolean legacyMatch = MessageDigest.isEqual(
                rawPassword.getBytes(StandardCharsets.UTF_8),
                storedHash.getBytes(StandardCharsets.UTF_8)
        );
        if (!legacyMatch) {
            return Optional.empty();
        }

        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        return Optional.of(userRepository.save(user));
    }

    public Optional<User> findById(int userId) {
        return userRepository.findById(userId);
    }

    private static boolean isBcryptHash(String value) {
        return value.startsWith("$2a$") || value.startsWith("$2b$") || value.startsWith("$2y$");
    }
}
