package com.bns.bnsride.controller;

import com.bns.bnsride.model.User;
import com.bns.bnsride.repository.UserRepository;
import com.bns.bnsride.service.DriverVerificationService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/driver")
public class DriverVerificationController {

    private final UserRepository userRepository;
    private final DriverVerificationService verification;

    public DriverVerificationController(UserRepository userRepository,
                                        DriverVerificationService verification) {
        this.userRepository = userRepository;
        this.verification = verification;
    }

    private static ResponseEntity<?> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(Map.of("error", message));
    }

    @GetMapping("/verification")
    public ResponseEntity<?> summary(Authentication authentication) {
        Optional<User> me = userRepository.findByUniversityEmail(authentication.getName());
        if (me.isEmpty()) return error(HttpStatus.UNAUTHORIZED, "User not found");
        return ResponseEntity.ok(verification.summary(me.get()));
    }

    // the app asks for a one-time camera session before it opens the camera
    @PostMapping("/documents/challenge")
    public ResponseEntity<?> challenge(@RequestBody Map<String, String> body,
                                       Authentication authentication) {
        Optional<User> me = userRepository.findByUniversityEmail(authentication.getName());
        if (me.isEmpty()) return error(HttpStatus.UNAUTHORIZED, "User not found");
        try {
            return ResponseEntity.ok(verification.issueChallenge(me.get(), body.get("type")));
        } catch (IllegalArgumentException e) {
            return error(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    @PostMapping(value = "/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> submit(@RequestParam("file") MultipartFile file,
                                    @RequestParam Map<String, String> params,
                                    Authentication authentication) {
        Optional<User> me = userRepository.findByUniversityEmail(authentication.getName());
        if (me.isEmpty()) return error(HttpStatus.UNAUTHORIZED, "User not found");
        try {
            verification.submit(me.get(), params.get("type"), params.get("token"), file, params);
            return ResponseEntity.ok(verification.summary(me.get()));
        } catch (DriverVerificationService.RateLimited e) {
            return error(HttpStatus.TOO_MANY_REQUESTS, e.getMessage());
        } catch (IllegalArgumentException e) {
            return error(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }
}