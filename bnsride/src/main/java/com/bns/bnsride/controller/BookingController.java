package com.bns.bnsride.controller;

import com.bns.bnsride.dto.BookingResponse;
import com.bns.bnsride.dto.TripResponse;
import com.bns.bnsride.model.Booking;
import com.bns.bnsride.model.Trip;
import com.bns.bnsride.model.User;
import com.bns.bnsride.repository.BookingRepository;
import com.bns.bnsride.repository.TripRepository;
import com.bns.bnsride.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
public class BookingController {

    private final TripRepository tripRepository;
    private final UserRepository userRepository;
    private final BookingRepository bookingRepository;

    public BookingController(TripRepository tripRepository,
                             UserRepository userRepository,
                             BookingRepository bookingRepository) {
        this.tripRepository = tripRepository;
        this.userRepository = userRepository;
        this.bookingRepository = bookingRepository;
    }

    private static String directionOf(Trip t) {
        return t.getDirection() == null ? "TO_UNIVERSITY" : t.getDirection();
    }

    private static boolean isFemale(User u) {
        return "female".equalsIgnoreCase(u.getGender());
    }

    private static BookingResponse toResponse(Booking b) {
        return new BookingResponse(
                b.getId(),
                b.getStatus(),
                b.getCreatedAt().toString(),
                TripController.toResponse(b.getTrip())
        );
    }

    @GetMapping("/api/trips/search")
    public ResponseEntity<?> search(@RequestParam(required = false) Long universityId,
                                    @RequestParam(required = false) String direction,
                                    @RequestParam(required = false) String date,
                                    Authentication authentication) {

        Optional<User> found = userRepository.findByUniversityEmail(authentication.getName());
        if (found.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "User not found"));
        }
        User me = found.get();

        String dir = null;
        if (direction != null && !direction.isBlank()) {
            dir = direction.trim().toUpperCase();
            if (!dir.equals("TO_UNIVERSITY") && !dir.equals("FROM_UNIVERSITY")) {
                return ResponseEntity.badRequest()
                        .body(Map.of("error", "direction must be TO_UNIVERSITY or FROM_UNIVERSITY"));
            }
        }

        LocalDate day = null;
        if (date != null && !date.isBlank()) {
            try {
                day = LocalDate.parse(date.trim());
            } catch (DateTimeParseException e) {
                return ResponseEntity.badRequest()
                        .body(Map.of("error", "date must look like 2026-10-25"));
            }
        }

        final String wantedDir = dir;
        final LocalDate wantedDay = day;
        boolean female = isFemale(me);

        List<TripResponse> result = tripRepository
                .findByStatusAndAvailableSeatsGreaterThanAndDepartureTimeAfterOrderByDepartureTimeAsc(
                        "OPEN", 0, LocalDateTime.now())
                .stream()
                .filter(t -> !t.getDriver().getId().equals(me.getId()))
                .filter(t -> !t.isFemaleOnly() || female)
                .filter(t -> universityId == null
                        || (t.getUniversity() != null
                        && t.getUniversity().getId().equals(universityId)))
                .filter(t -> wantedDir == null || directionOf(t).equals(wantedDir))
                .filter(t -> wantedDay == null
                        || t.getDepartureTime().toLocalDate().equals(wantedDay))
                .map(TripController::toResponse)
                .toList();

        return ResponseEntity.ok(result);
    }

    @PostMapping("/api/trips/{id}/book")
    @Transactional
    public ResponseEntity<?> book(@PathVariable Long id, Authentication authentication) {

        Optional<User> found = userRepository.findByUniversityEmail(authentication.getName());
        if (found.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "User not found"));
        }
        User me = found.get();

        Optional<Trip> tripOpt = tripRepository.findByIdForUpdate(id);
        if (tripOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "Trip not found"));
        }
        Trip trip = tripOpt.get();

        if (trip.getDriver().getId().equals(me.getId())) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "You cannot book your own trip"));
        }
        if (!"OPEN".equals(trip.getStatus())
                || !trip.getDepartureTime().isAfter(LocalDateTime.now())) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "This trip is no longer available"));
        }
        if (trip.isFemaleOnly() && !isFemale(me)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "This trip is for female passengers only"));
        }
        if (trip.getAvailableSeats() < 1) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "No seats left on this trip"));
        }
        if (bookingRepository.existsByTripIdAndPassengerId(trip.getId(), me.getId())) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "You already booked this trip"));
        }

        trip.setAvailableSeats(trip.getAvailableSeats() - 1);
        if (trip.getAvailableSeats() == 0) {
            trip.setStatus("FULL");
        }
        tripRepository.save(trip);

        Booking booking = new Booking();
        booking.setTrip(trip);
        booking.setPassenger(me);
        booking.setStatus("CONFIRMED");
        bookingRepository.save(booking);

        return ResponseEntity.ok(toResponse(booking));
    }

    @GetMapping("/api/bookings/mine")
    public ResponseEntity<?> myBookings(Authentication authentication) {

        Optional<User> found = userRepository.findByUniversityEmail(authentication.getName());
        if (found.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "User not found"));
        }

        List<BookingResponse> list = bookingRepository
                .findByPassengerIdOrderByCreatedAtDesc(found.get().getId())
                .stream()
                .map(BookingController::toResponse)
                .toList();

        return ResponseEntity.ok(list);
    }
}