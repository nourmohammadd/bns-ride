package com.bns.bnsride.controller;

import com.bns.bnsride.model.DeviceToken;
import com.bns.bnsride.model.User;
import com.bns.bnsride.repository.DeviceTokenRepository;
import com.bns.bnsride.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/devices")
public class DeviceController {

    private final DeviceTokenRepository deviceTokenRepository;
    private final UserRepository userRepository;

    public DeviceController(DeviceTokenRepository deviceTokenRepository,
                            UserRepository userRepository) {
        this.deviceTokenRepository = deviceTokenRepository;
        this.userRepository = userRepository;
    }

    @PostMapping
    @Transactional
    public ResponseEntity<?> register(@RequestBody Map<String, String> body,
                                      Authentication authentication) {
        Optional<User> me = userRepository.findByUniversityEmail(authentication.getName());
        if (me.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "User not found"));
        }

        String token = body.get("token") == null ? "" : body.get("token").trim();
        if (token.isEmpty() || token.length() > 512) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid token"));
        }

        DeviceToken device = deviceTokenRepository.findByToken(token).orElseGet(DeviceToken::new);
        device.setToken(token);
        device.setUser(me.get());
        device.setUpdatedAt(LocalDateTime.now());
        deviceTokenRepository.save(device);

        return ResponseEntity.ok(Map.of("ok", true));
    }

    @PostMapping("/unregister")
    @Transactional
    public ResponseEntity<?> unregister(@RequestBody Map<String, String> body,
                                        Authentication authentication) {
        Optional<User> me = userRepository.findByUniversityEmail(authentication.getName());
        if (me.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "User not found"));
        }

        String token = body.get("token") == null ? "" : body.get("token").trim();
        deviceTokenRepository.findByToken(token).ifPresent(d -> {
            if (d.getUser().getId().equals(me.get().getId())) {
                deviceTokenRepository.delete(d);
            }
        });

        return ResponseEntity.ok(Map.of("ok", true));
    }
}