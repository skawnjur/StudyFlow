package com.cituccs.studyflow.Controller;

import com.cituccs.studyflow.DTO.AuthResponse;
import com.cituccs.studyflow.DTO.ForgotPasswordRequest;
import com.cituccs.studyflow.DTO.GoogleLoginRequest;
import com.cituccs.studyflow.DTO.LoginRequest;
import com.cituccs.studyflow.DTO.RegisterRequest;
import com.cituccs.studyflow.DTO.ResetPasswordRequest;
import com.cituccs.studyflow.DTO.UserResponse;
import com.cituccs.studyflow.Entity.User;
import com.cituccs.studyflow.Security.JwtService;
import com.cituccs.studyflow.Security.SecurityUtils;
import com.cituccs.studyflow.Service.GoogleAuthService;
import com.cituccs.studyflow.Service.PasswordResetService;
import com.cituccs.studyflow.Service.UserService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;
    private final JwtService jwtService;
    private final PasswordResetService passwordResetService;
    private final GoogleAuthService googleAuthService;

    public UserController(UserService userService,
                          JwtService jwtService,
                          PasswordResetService passwordResetService,
                          GoogleAuthService googleAuthService) {
        this.userService = userService;
        this.jwtService = jwtService;
        this.passwordResetService = passwordResetService;
        this.googleAuthService = googleAuthService;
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

    @PostMapping("/google")
    public ResponseEntity<?> googleLogin(@RequestBody(required = false) GoogleLoginRequest request) {
        try {
            User user = googleAuthService.authenticate(request);
            String token = jwtService.generateToken(user.getUserID(), user.getEmail());
            return ResponseEntity.ok(new AuthResponse(token, UserResponse.from(user)));
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("error", ex.getMessage()));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", ex.getMessage()));
        }
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<Map<String, String>> forgotPassword(@RequestBody(required = false) ForgotPasswordRequest request) {
        String email = request != null ? request.getEmail() : null;
        passwordResetService.requestPasswordReset(email);
        // Always return the same generic message so callers cannot probe which emails are registered.
        return ResponseEntity.ok(Map.of(
                "message", "If an account exists for that email, a 6-digit reset code has been sent."
        ));
    }

    @PostMapping("/reset-password")
    public ResponseEntity<Map<String, String>> resetPassword(@RequestBody(required = false) ResetPasswordRequest request) {
        try {
            String email = request != null ? request.getEmail() : null;
            String code = request != null ? request.getCode() : null;
            String newPassword = request != null ? request.getNewPassword() : null;
            passwordResetService.resetPassword(email, code, newPassword);
            return ResponseEntity.ok(Map.of(
                    "message", "Your password has been reset. You can now log in with your new password."
            ));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @GetMapping("/me")
    public ResponseEntity<?> me() {
        int currentUserId = SecurityUtils.requireCurrentUserId();
        return userService.findById(currentUserId)
                .<ResponseEntity<?>>map(user -> ResponseEntity.ok(UserResponse.from(user)))
                .orElseGet(() -> ResponseEntity.status(401).body(Map.of("error", "Session is no longer valid")));
    }
}
