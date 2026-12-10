// UserController.java
package com.cituccs.studyflow.Controller;

import com.cituccs.studyflow.Entity.User;
import com.cituccs.studyflow.Service.UserService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/users")
@CrossOrigin(origins = "*")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @PostMapping("/register")
    public ResponseEntity<?> register(@RequestBody User user) {
        try {
            Optional<User> savedUser = userService.register(user);
            if (savedUser.isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("error", "Email already registered"));
            }
            return ResponseEntity.ok(savedUser.get());
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody Map<String, String> credentials) {
        String email = credentials.get("email");
        String password = credentials.get("passwordHash");

        Optional<User> loggedInUser = userService.login(email, password);
        if (loggedInUser.isEmpty()) {
            return ResponseEntity.status(401).body(Map.of("error", "Invalid credentials"));
        }
        return ResponseEntity.ok(loggedInUser.get());
    }
}