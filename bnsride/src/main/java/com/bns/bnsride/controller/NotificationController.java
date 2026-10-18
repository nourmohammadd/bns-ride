package com.bns.bnsride.controller;

import com.bns.bnsride.dto.NotificationResponse;
import com.bns.bnsride.model.Notification;
import com.bns.bnsride.model.User;
import com.bns.bnsride.repository.NotificationRepository;
import com.bns.bnsride.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;

    public NotificationController(NotificationRepository notificationRepository,
                                  UserRepository userRepository) {
        this.notificationRepository = notificationRepository;
        this.userRepository = userRepository;
    }

    private static ResponseEntity<?> unauthorized() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(Map.of("error", "User not found"));
    }

    private static NotificationResponse toResponse(Notification n) {
        return new NotificationResponse(
                n.getId(), n.getType(), n.getTitle(), n.getBody(),
                n.getTripId(), n.isSeen(), n.getCreatedAt().toString());
    }

    @GetMapping
    public ResponseEntity<?> list(Authentication authentication) {
        Optional<User> me = userRepository.findByUniversityEmail(authentication.getName());
        if (me.isEmpty()) return unauthorized();

        List<NotificationResponse> list = notificationRepository
                .findTop50ByUserIdOrderByCreatedAtDesc(me.get().getId())
                .stream()
                .map(NotificationController::toResponse)
                .toList();
        return ResponseEntity.ok(list);
    }

    @GetMapping("/unread-count")
    public ResponseEntity<?> unreadCount(Authentication authentication) {
        Optional<User> me = userRepository.findByUniversityEmail(authentication.getName());
        if (me.isEmpty()) return unauthorized();

        return ResponseEntity.ok(Map.of(
                "count", notificationRepository.countByUserIdAndSeenFalse(me.get().getId())));
    }

    @PostMapping("/read-all")
    @Transactional
    public ResponseEntity<?> readAll(Authentication authentication) {
        Optional<User> me = userRepository.findByUniversityEmail(authentication.getName());
        if (me.isEmpty()) return unauthorized();

        for (Notification n : notificationRepository.findByUserIdAndSeenFalse(me.get().getId())) {
            n.setSeen(true);
            notificationRepository.save(n);
        }
        return ResponseEntity.ok(Map.of("ok", true));
    }

    @PostMapping("/{id}/read")
    @Transactional
    public ResponseEntity<?> read(@PathVariable Long id, Authentication authentication) {
        Optional<User> me = userRepository.findByUniversityEmail(authentication.getName());
        if (me.isEmpty()) return unauthorized();

        Optional<Notification> found = notificationRepository.findById(id);
        if (found.isEmpty() || !found.get().getUser().getId().equals(me.get().getId())) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "Notification not found"));
        }
        found.get().setSeen(true);
        notificationRepository.save(found.get());
        return ResponseEntity.ok(Map.of("ok", true));
    }
}