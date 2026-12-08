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

    // Register a new user; returns empty Optional if the email is already taken
    public Optional<User> register(User user) {
        if (userRepository.findByEmail(user.getEmail()).isPresent()) {
            return Optional.empty();
        }
        return Optional.of(userRepository.save(user));
    }

    // Verify login credentials; returns the User if email & passwordHash match, otherwise empty Optional
    public Optional<User> login(String email, String passwordHash) {
        return userRepository.findByEmail(email)
                .filter(u -> u.getPasswordHash().equals(passwordHash));
    }
}
