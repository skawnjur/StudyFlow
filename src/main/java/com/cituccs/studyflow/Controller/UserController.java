package com.cituccs.studyflow.Controller;

import com.cituccs.studyflow.DTO.AuthResponse;
import com.cituccs.studyflow.DTO.LoginRequest;
import com.cituccs.studyflow.DTO.RegisterRequest;
import com.cituccs.studyflow.DTO.UserResponse;
import com.cituccs.studyflow.Entity.User;
import com.cituccs.studyflow.Security.JwtService;
import com.cituccs.studyflow.Security.SecurityUtils;
import com.cituccs.studyflow.Service.UserService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;
    private final JwtService jwtService;

    public UserController(UserService userService, JwtService jwtService) {
        this.userService = userService;
        this.jwtService = jwtService;
    }

    @PostMapping("/register")
    public ResponseEntity<?> register(@RequestBody RegisterRequest request) {
        try {
            Optional<User> savedUser = userService.register(request);
            if (savedUser.isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("error", "Email already registered"));
            }
            User user = savedUser.get();
            String token = jwtService.generateToken(user.getUserID(), user.getEmail());
            return ResponseEntity.ok(new AuthResponse(token, UserResponse.from(user)));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody LoginRequest request) {
        Optional<User> loggedInUser = userService.login(request);
        if (loggedInUser.isEmpty()) {
            return ResponseEntity.status(401).body(Map.of("error", "Invalid credentials"));
        }
        User user = loggedInUser.get();
        String token = jwtService.generateToken(user.getUserID(), user.getEmail());
        return ResponseEntity.ok(new AuthResponse(token, UserResponse.from(user)));
    }

    @GetMapping("/me")
    public ResponseEntity<?> me() {
        int currentUserId = SecurityUtils.requireCurrentUserId();
        return userService.findById(currentUserId)
                .<ResponseEntity<?>>map(user -> ResponseEntity.ok(UserResponse.from(user)))
                .orElseGet(() -> ResponseEntity.status(401).body(Map.of("error", "Session is no longer valid")));
    }
}
