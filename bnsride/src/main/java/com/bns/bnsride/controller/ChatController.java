package com.bns.bnsride.controller;

import com.bns.bnsride.dto.ChatMessageResponse;
import com.bns.bnsride.dto.ChatResponse;
import com.bns.bnsride.model.Booking;
import com.bns.bnsride.model.ChatMessage;
import com.bns.bnsride.model.User;
import com.bns.bnsride.repository.BookingRepository;
import com.bns.bnsride.repository.ChatMessageRepository;
import com.bns.bnsride.repository.UserRepository;
import com.bns.bnsride.service.NotificationService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
public class ChatController {

    private static final int MAX_LENGTH = 1000;

    private final BookingRepository bookingRepository;
    private final UserRepository userRepository;
    private final ChatMessageRepository messageRepository;
    private final NotificationService notifications;

    public ChatController(BookingRepository bookingRepository,
                          UserRepository userRepository,
                          ChatMessageRepository messageRepository,
                          NotificationService notifications) {
        this.bookingRepository = bookingRepository;
        this.userRepository = userRepository;
        this.messageRepository = messageRepository;
        this.notifications = notifications;
    }

    private static ResponseEntity<?> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(Map.of("error", message));
    }

    private record Access(Booking booking, User me, User partner, HttpStatus status, String error) {
        static Access ok(Booking b, User me, User partner) {
            return new Access(b, me, partner, null, null);
        }

        static Access fail(HttpStatus status, String error) {
            return new Access(null, null, null, status, error);
        }

        boolean failed() {
            return error != null;
        }
    }

    // Only the driver of the trip and the passenger of the booking can use this chat.
    private Access resolve(Long bookingId, Authentication authentication) {
        Optional<User> meOpt = userRepository.findByUniversityEmail(authentication.getName());
        if (meOpt.isEmpty()) {
            return Access.fail(HttpStatus.UNAUTHORIZED, "User not found");
        }
        Optional<Booking> bookingOpt = bookingRepository.findById(bookingId);
        if (bookingOpt.isEmpty()) {
            return Access.fail(HttpStatus.NOT_FOUND, "Booking not found");
        }

        User me = meOpt.get();
        Booking booking = bookingOpt.get();
        User driver = booking.getTrip().getDriver();
        User passenger = booking.getPassenger();

        boolean isDriver = driver.getId().equals(me.getId());
        boolean isPassenger = passenger.getId().equals(me.getId());
        if (!isDriver && !isPassenger) {
            return Access.fail(HttpStatus.FORBIDDEN, "This chat is not yours");
        }

        String status = booking.getStatus();
        if (!"CONFIRMED".equals(status) && !"CANCELLED".equals(status)) {
            return Access.fail(HttpStatus.BAD_REQUEST,
                    "Chat opens once the driver accepts the request");
        }

        return Access.ok(booking, me, isDriver ? passenger : driver);
    }

    private static boolean isOpen(Booking b) {
        String trip = b.getTrip().getStatus();
        return "CONFIRMED".equals(b.getStatus())
                && ("OPEN".equals(trip) || "FULL".equals(trip) || "IN_PROGRESS".equals(trip));
    }

    private static String closedReason(Booking b) {
        if (isOpen(b)) return null;
        if (!"CONFIRMED".equals(b.getStatus())) return "This booking was cancelled";
        return switch (b.getTrip().getStatus()) {
            case "COMPLETED" -> "This trip is finished. The chat is now read-only";
            default -> "This trip was cancelled";
        };
    }

    private static ChatMessageResponse toResponse(ChatMessage m, User me) {
        return new ChatMessageResponse(
                m.getId(),
                m.getSender().getId().equals(me.getId()),
                m.getContent(),
                m.getCreatedAt().toString());
    }

    @GetMapping("/api/bookings/{id}/chat")
    public ResponseEntity<?> chat(@PathVariable Long id,
                                  @RequestParam(defaultValue = "0") long after,
                                  Authentication authentication) {
        Access a = resolve(id, authentication);
        if (a.failed()) {
            return error(a.status(), a.error());
        }

        List<ChatMessageResponse> messages = messageRepository
                .findByBookingIdAndIdGreaterThanOrderByIdAsc(id, after)
                .stream()
                .map(m -> toResponse(m, a.me()))
                .toList();

        return ResponseEntity.ok(new ChatResponse(
                isOpen(a.booking()),
                closedReason(a.booking()),
                a.partner().getFullName(),
                a.partner().getId(),
                messages));
    }

    @PostMapping("/api/bookings/{id}/messages")
    @Transactional
    public ResponseEntity<?> send(@PathVariable Long id,
                                  @RequestBody Map<String, String> body,
                                  Authentication authentication) {
        Access a = resolve(id, authentication);
        if (a.failed()) {
            return error(a.status(), a.error());
        }
        if (!isOpen(a.booking())) {
            return error(HttpStatus.BAD_REQUEST, closedReason(a.booking()));
        }

        String text = body.get("text") == null ? "" : body.get("text").trim();
        if (text.isEmpty()) {
            return error(HttpStatus.BAD_REQUEST, "Message cannot be empty");
        }
        if (text.length() > MAX_LENGTH) {
            return error(HttpStatus.BAD_REQUEST,
                    "Message must be at most " + MAX_LENGTH + " characters");
        }

        ChatMessage message = new ChatMessage();
        message.setBooking(a.booking());
        message.setSender(a.me());
        message.setContent(text);
        messageRepository.save(message);

        notifications.push(a.partner(), "CHAT_MESSAGE", a.me().getFullName(), text,
                a.booking().getTrip().getId());

        return ResponseEntity.ok(toResponse(message, a.me()));
    }
}