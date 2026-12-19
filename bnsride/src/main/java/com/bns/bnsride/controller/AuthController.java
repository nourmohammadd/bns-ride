package com.bns.bnsride.controller;

import com.bns.bnsride.dto.EmailRequest;
import com.bns.bnsride.dto.LoginRequest;
import com.bns.bnsride.dto.RegisterRequest;
import com.bns.bnsride.dto.VerifyRequest;
import com.bns.bnsride.model.University;
import com.bns.bnsride.model.User;
import com.bns.bnsride.repository.UniversityRepository;
import com.bns.bnsride.repository.UserRepository;
import com.bns.bnsride.security.JwtService;
import com.bns.bnsride.service.EmailService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.bns.bnsride.dto.ResetPasswordRequest;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private static final int CODE_VALID_MINUTES = 10;
    private static final int MAX_ATTEMPTS = 5;
    private static final int RESEND_COOLDOWN_SECONDS = 60;

    private final SecureRandom secureRandom = new SecureRandom();

    private final UserRepository userRepository;
    private final UniversityRepository universityRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final EmailService emailService;

    public AuthController(UserRepository userRepository,
                          UniversityRepository universityRepository,
                          PasswordEncoder passwordEncoder,
                          JwtService jwtService,
                          EmailService emailService) {
        this.userRepository = userRepository;
        this.universityRepository = universityRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.emailService = emailService;
    }

    private void issueCode(User user) {
        String code = String.format("%06d", secureRandom.nextInt(1_000_000));
        user.setVerificationCodeHash(passwordEncoder.encode(code));
        user.setVerificationExpiresAt(LocalDateTime.now().plusMinutes(CODE_VALID_MINUTES));
        user.setVerificationAttempts(0);
        userRepository.save(user);
        emailService.sendVerificationCode(user.getUniversityEmail(), code);
    }

    @PostMapping("/register")
    public ResponseEntity<Map<String, Object>> register(@RequestBody RegisterRequest req) {

        if (req.getFullName() == null || req.getFullName().isBlank()
                || req.getUniversityEmail() == null
                || req.getPassword() == null || req.getPassword().length() < 6) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Name, email and a password of at least 6 characters are required"));
        }

        if (req.getUniversityId() == null) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Please choose your university"));
        }

        Optional<University> uniOpt = universityRepository
                .findById(req.getUniversityId())
                .filter(University::isActive);
        if (uniOpt.isEmpty()) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "University not found"));
        }
        University university = uniOpt.get();

        List<String> domains = university.emailDomainList();
        if (domains.isEmpty()) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Registration for this university is not open yet"));
        }

        String email = req.getUniversityEmail().trim().toLowerCase();

        if (domains.stream().noneMatch(d -> email.endsWith("@" + d))) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Use your " + university.getName() + " student email"));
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
        user.setUniversity(university);
        user.setVerified(false);
        userRepository.save(user);

        issueCode(user);

        return ResponseEntity.ok(Map.of(
                "message", "Registered. A verification code was sent to your university email",
                "id", user.getId()
        ));
    }

    @PostMapping("/verify")
    public ResponseEntity<Map<String, Object>> verify(@RequestBody VerifyRequest req) {

        if (req.getUniversityEmail() == null || req.getCode() == null) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Email and code are required"));
        }

        String email = req.getUniversityEmail().trim().toLowerCase();
        Optional<User> found = userRepository.findByUniversityEmail(email);

        if (found.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid code"));
        }

        User user = found.get();

        if (user.isVerified()) {
            return ResponseEntity.ok(Map.of("message", "Email already verified"));
        }

        if (user.getVerificationCodeHash() == null
                || user.getVerificationExpiresAt() == null
                || LocalDateTime.now().isAfter(user.getVerificationExpiresAt())) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Code expired, request a new one"));
        }

        if (user.getVerificationAttempts() >= MAX_ATTEMPTS) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(Map.of("error", "Too many attempts, request a new code"));
        }

        user.setVerificationAttempts(user.getVerificationAttempts() + 1);

        if (!passwordEncoder.matches(req.getCode().trim(), user.getVerificationCodeHash())) {
            userRepository.save(user);
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid code"));
        }

        user.setVerified(true);
        user.setVerificationCodeHash(null);
        user.setVerificationExpiresAt(null);
        user.setVerificationAttempts(0);
        userRepository.save(user);

        return ResponseEntity.ok(Map.of("message", "Email verified successfully"));
    }

    @PostMapping("/resend")
    public ResponseEntity<Map<String, Object>> resend(@RequestBody EmailRequest req) {

        if (req.getUniversityEmail() == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Email is required"));
        }

        String email = req.getUniversityEmail().trim().toLowerCase();
        Optional<User> found = userRepository.findByUniversityEmail(email);

        String genericReply = "If the account exists and is not verified, a new code was sent";

        if (found.isEmpty() || found.get().isVerified()) {
            return ResponseEntity.ok(Map.of("message", genericReply));
        }

        User user = found.get();

        if (user.getVerificationExpiresAt() != null) {
            LocalDateTime sentAt = user.getVerificationExpiresAt().minusMinutes(CODE_VALID_MINUTES);
            if (LocalDateTime.now().isBefore(sentAt.plusSeconds(RESEND_COOLDOWN_SECONDS))) {
                return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                        .body(Map.of("error", "Please wait a minute before requesting another code"));
            }
        }

        issueCode(user);
        return ResponseEntity.ok(Map.of("message", genericReply));
    }

        private void issueResetCode(User user) {
        String code = String.format("%06d", secureRandom.nextInt(1_000_000));
        user.setVerificationCodeHash(passwordEncoder.encode(code));
        user.setVerificationExpiresAt(LocalDateTime.now().plusMinutes(CODE_VALID_MINUTES));
        user.setVerificationAttempts(0);
        userRepository.save(user);
        emailService.sendResetCode(user.getUniversityEmail(), code);
    }

    @PostMapping("/forgot")
    public ResponseEntity<Map<String, Object>> forgot(@RequestBody EmailRequest req) {

        if (req.getUniversityEmail() == null || req.getUniversityEmail().isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Email is required"));
        }

        String email = req.getUniversityEmail().trim().toLowerCase();
        String genericReply = "If the account exists, a reset code was sent to its email";

        Optional<User> found = userRepository.findByUniversityEmail(email);
        if (found.isEmpty() || !found.get().isVerified()) {
            return ResponseEntity.ok(Map.of("message", genericReply));
        }

        User user = found.get();

        if (user.getVerificationExpiresAt() != null) {
            LocalDateTime sentAt = user.getVerificationExpiresAt().minusMinutes(CODE_VALID_MINUTES);
            if (LocalDateTime.now().isBefore(sentAt.plusSeconds(RESEND_COOLDOWN_SECONDS))) {
                return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                        .body(Map.of("error", "Please wait a minute before requesting another code"));
            }
        }

        issueResetCode(user);
        return ResponseEntity.ok(Map.of("message", genericReply));
    }

    @PostMapping("/reset")
    public ResponseEntity<Map<String, Object>> reset(@RequestBody ResetPasswordRequest req) {

        if (req.getUniversityEmail() == null || req.getCode() == null
                || req.getNewPassword() == null || req.getNewPassword().length() < 6) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Email, code and a new password of at least 6 characters are required"));
        }

        String email = req.getUniversityEmail().trim().toLowerCase();
        Optional<User> found = userRepository.findByUniversityEmail(email);

        if (found.isEmpty() || !found.get().isVerified()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid code"));
        }

        User user = found.get();

        if (user.getVerificationCodeHash() == null
                || user.getVerificationExpiresAt() == null
                || LocalDateTime.now().isAfter(user.getVerificationExpiresAt())) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Code expired, request a new one"));
        }

        if (user.getVerificationAttempts() >= MAX_ATTEMPTS) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(Map.of("error", "Too many attempts, request a new code"));
        }

        user.setVerificationAttempts(user.getVerificationAttempts() + 1);

        if (!passwordEncoder.matches(req.getCode().trim(), user.getVerificationCodeHash())) {
            userRepository.save(user);
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid code"));
        }

        user.setPassword(passwordEncoder.encode(req.getNewPassword()));
        user.setVerificationCodeHash(null);
        user.setVerificationExpiresAt(null);
        user.setVerificationAttempts(0);
        userRepository.save(user);

        return ResponseEntity.ok(Map.of("message", "Password changed. You can now log in"));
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

        if (user.isSuspended()) {
            String why = user.getSuspendedReason();
            String message = "Your account has been suspended"
                    + (why == null || why.isBlank() ? "" : ": " + why);
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", message, "code", "ACCOUNT_SUSPENDED"));
        }

        if (!user.isVerified()) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Email not verified", "code", "EMAIL_NOT_VERIFIED"));
        }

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