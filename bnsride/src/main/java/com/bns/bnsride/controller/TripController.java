package com.bns.bnsride.controller;

import com.bns.bnsride.dto.CreateTripRequest;
import com.bns.bnsride.dto.TripResponse;
import com.bns.bnsride.model.Trip;
import com.bns.bnsride.model.User;
import com.bns.bnsride.repository.TripRepository;
import com.bns.bnsride.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/trips")
public class TripController {

    private static final int MAX_SEATS = 8;

    private final TripRepository tripRepository;
    private final UserRepository userRepository;

    public TripController(TripRepository tripRepository, UserRepository userRepository) {
        this.tripRepository = tripRepository;
        this.userRepository = userRepository;
    }

    private TripResponse toResponse(Trip t) {
        return new TripResponse(
                t.getId(),
                t.getFromLocation(),
                t.getToLocation(),
                t.getDepartureTime().toString(),
                t.getTotalSeats(),
                t.getAvailableSeats(),
                t.isFemaleOnly(),
                t.getStatus(),
                t.getDriver().getFullName()
        );
    }

    @PostMapping
    public ResponseEntity<?> create(@RequestBody CreateTripRequest req, Authentication authentication) {

        Optional<User> found = userRepository.findByUniversityEmail(authentication.getName());
        if (found.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "User not found"));
        }
        User driver = found.get();

        if (req.getFromLocation() == null || req.getFromLocation().isBlank()
                || req.getToLocation() == null || req.getToLocation().isBlank()) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Departure and destination are required"));
        }

        LocalDateTime departure;
        try {
            departure = LocalDateTime.parse(req.getDepartureTime());
        } catch (DateTimeParseException | NullPointerException e) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "departureTime must look like 2026-10-20T08:00"));
        }

        if (!departure.isAfter(LocalDateTime.now())) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Departure time must be in the future"));
        }

        if (req.getSeats() == null || req.getSeats() < 1 || req.getSeats() > MAX_SEATS) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Seats must be between 1 and " + MAX_SEATS));
        }

        if (req.isFemaleOnly() && !"female".equalsIgnoreCase(driver.getGender())) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Only female drivers can offer female-only rides"));
        }

        Trip trip = new Trip();
        trip.setDriver(driver);
        trip.setFromLocation(req.getFromLocation().trim());
        trip.setToLocation(req.getToLocation().trim());
        trip.setDepartureTime(departure);
        trip.setTotalSeats(req.getSeats());
        trip.setAvailableSeats(req.getSeats());
        trip.setFemaleOnly(req.isFemaleOnly());
        trip.setStatus("OPEN");
        tripRepository.save(trip);

        return ResponseEntity.ok(toResponse(trip));
    }

    @GetMapping("/mine")
    public ResponseEntity<?> mine(Authentication authentication) {

        Optional<User> found = userRepository.findByUniversityEmail(authentication.getName());
        if (found.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "User not found"));
        }

        List<TripResponse> trips = tripRepository
                .findByDriverIdOrderByDepartureTimeDesc(found.get().getId())
                .stream()
                .map(this::toResponse)
                .toList();

        return ResponseEntity.ok(trips);
    }
}