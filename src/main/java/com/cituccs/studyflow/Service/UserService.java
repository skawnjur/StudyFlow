package com.cituccs.studyflow.Service;

import com.cituccs.studyflow.Entity.User;
import com.cituccs.studyflow.Repository.UserRepository;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
public class UserService {

    private final UserRepository userRepository;

    public UserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    // Register a new user; rejects missing email/password and returns empty Optional if the email is already taken
    public Optional<User> register(User user) {
        if (user == null
                || user.getEmail() == null || user.getEmail().isBlank()
                || user.getPasswordHash() == null || user.getPasswordHash().isBlank()) {
            throw new IllegalArgumentException("Email and password are required");
        }
        String trimmedEmail = user.getEmail().trim();
        user.setEmail(trimmedEmail);
        if (userRepository.findByEmail(trimmedEmail).isPresent()) {
            return Optional.empty();
        }
        return Optional.of(userRepository.save(user));
    }

    // Verify login credentials; returns the User if email & passwordHash match, otherwise empty Optional
    public Optional<User> login(String email, String passwordHash) {
        if (email == null || email.isBlank() || passwordHash == null || passwordHash.isBlank()) {
            return Optional.empty();
        }
        return userRepository.findByEmail(email.trim())
                .filter(u -> passwordHash.equals(u.getPasswordHash()));
    }
}
