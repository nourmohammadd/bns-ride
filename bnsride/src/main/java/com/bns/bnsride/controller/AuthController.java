package com.bns.bnsride.controller;

import com.bns.bnsride.dto.LoginRequest;
import com.bns.bnsride.dto.RegisterRequest;
import com.bns.bnsride.model.User;
import com.bns.bnsride.repository.UserRepository;
import com.bns.bnsride.security.JwtService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private static final List<String> UNIVERSITY_DOMAINS =
            List.of("@student.birzeit.edu", "@stbzu.birzeit.edu");

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthController(UserRepository userRepository,
                          PasswordEncoder passwordEncoder,
                          JwtService jwtService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @PostMapping("/register")
    public ResponseEntity<Map<String, Object>> register(@RequestBody RegisterRequest req) {

        if (req.getFullName() == null || req.getFullName().isBlank()
                || req.getUniversityEmail() == null
                || req.getPassword() == null || req.getPassword().length() < 6) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Name, email and a password of at least 6 characters are required"));
        }

        String email = req.getUniversityEmail().trim().toLowerCase();

        if (UNIVERSITY_DOMAINS.stream().noneMatch(email::endsWith)) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Only university emails are allowed"));
        }

        String role = req.getRole() == null ? "" : req.getRole().toUpperCase();
        if (!role.equals("PASSENGER") && !role.equals("DRIVER")) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Role must be PASSENGER or DRIVER"));
        }

        if (userRepository.existsByUniversityEmail(email)) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "This email is already registered"));
        }

        User user = new User();
        user.setFullName(req.getFullName().trim());
        user.setUniversityEmail(email);
        user.setPassword(passwordEncoder.encode(req.getPassword()));
        user.setGender(req.getGender());
        user.setRole(role);
        user.setVerified(false);
        userRepository.save(user);

        return ResponseEntity.ok(Map.of(
                "message", "Registered successfully",
                "id", user.getId()
        ));
    }

    @PostMapping("/login")
    public ResponseEntity<Map<String, Object>> login(@RequestBody LoginRequest req) {

        if (req.getUniversityEmail() == null || req.getPassword() == null) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Email and password are required"));
        }

        String email = req.getUniversityEmail().trim().toLowerCase();
        Optional<User> found = userRepository.findByUniversityEmail(email);

        if (found.isEmpty() || !passwordEncoder.matches(req.getPassword(), found.get().getPassword())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Invalid email or password"));
        }

        User user = found.get();
        String token = jwtService.generateToken(user.getId(), user.getUniversityEmail(), user.getRole());

        return ResponseEntity.ok(Map.of(
                "token", token,
                "id", user.getId(),
                "fullName", user.getFullName(),
                "role", user.getRole(),
                "verified", user.isVerified()
        ));
    }
}