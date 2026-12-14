package com.bns.bnsride.controller;

import com.bns.bnsride.model.Booking;
import com.bns.bnsride.model.Trip;
import com.bns.bnsride.model.User;
import com.bns.bnsride.repository.BookingRepository;
import com.bns.bnsride.repository.TripRepository;
import com.bns.bnsride.repository.UserRepository;
import com.bns.bnsride.service.NotificationService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
public class TripLifecycleController {

    private static final int START_EARLY_MINUTES = 30;

    private final TripRepository tripRepository;
    private final UserRepository userRepository;
    private final BookingRepository bookingRepository;
    private final NotificationService notifications;

    public TripLifecycleController(TripRepository tripRepository,
                                   UserRepository userRepository,
                                   BookingRepository bookingRepository,
                                   NotificationService notifications) {
        this.tripRepository = tripRepository;
        this.userRepository = userRepository;
        this.bookingRepository = bookingRepository;
        this.notifications = notifications;
    }

    private static ResponseEntity<?> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(Map.of("error", message));
    }

    @PostMapping("/api/trips/{id}/start")
    @Transactional
    public ResponseEntity<?> start(@PathVariable Long id, Authentication authentication) {

        Optional<User> me = userRepository.findByUniversityEmail(authentication.getName());
        if (me.isEmpty()) {
            return error(HttpStatus.UNAUTHORIZED, "User not found");
        }

        Optional<Trip> tripOpt = tripRepository.findByIdForUpdate(id);
        if (tripOpt.isEmpty()) {
            return error(HttpStatus.NOT_FOUND, "Trip not found");
        }
        Trip trip = tripOpt.get();

        if (!trip.getDriver().getId().equals(me.get().getId())) {
            return error(HttpStatus.FORBIDDEN, "This is not your trip");
        }
        if (!"OPEN".equals(trip.getStatus()) && !"FULL".equals(trip.getStatus())) {
            return error(HttpStatus.BAD_REQUEST, "This trip cannot be started");
        }
        if (LocalDateTime.now().isBefore(trip.getDepartureTime().minusMinutes(START_EARLY_MINUTES))) {
            return error(HttpStatus.BAD_REQUEST,
                    "You can start the trip " + START_EARLY_MINUTES + " minutes before departure");
        }

        userRepository.findByIdForUpdate(me.get().getId());
        if (tripRepository.existsByDriverIdAndStatus(me.get().getId(), "IN_PROGRESS")) {
            return error(HttpStatus.CONFLICT, "Finish your current trip before starting another one");
        }

        trip.setStatus("IN_PROGRESS");
        trip.setStartedAt(LocalDateTime.now());
        tripRepository.save(trip);

        for (Booking b : bookingRepository.findByTripIdAndStatus(id, "PENDING")) {
            b.setStatus("REJECTED");
            bookingRepository.save(b);
            notifications.send(b.getPassenger(), "REQUEST_REJECTED", "Request declined",
                    NotificationService.route(trip) + " has already started", trip.getId());
        }
        for (Booking b : bookingRepository.findByTripIdAndStatus(id, "CONFIRMED")) {
            notifications.send(b.getPassenger(), "TRIP_STARTED", "Your trip has started",
                    "The driver started " + NotificationService.route(trip), trip.getId());
        }

        return ResponseEntity.ok(TripController.toResponse(trip));
    }

    @PostMapping("/api/trips/{id}/complete")
    @Transactional
    public ResponseEntity<?> complete(@PathVariable Long id, Authentication authentication) {

        Optional<User> me = userRepository.findByUniversityEmail(authentication.getName());
        if (me.isEmpty()) {
            return error(HttpStatus.UNAUTHORIZED, "User not found");
        }

        Optional<Trip> tripOpt = tripRepository.findByIdForUpdate(id);
        if (tripOpt.isEmpty()) {
            return error(HttpStatus.NOT_FOUND, "Trip not found");
        }
        Trip trip = tripOpt.get();

        if (!trip.getDriver().getId().equals(me.get().getId())) {
            return error(HttpStatus.FORBIDDEN, "This is not your trip");
        }
        if (!"IN_PROGRESS".equals(trip.getStatus())) {
            return error(HttpStatus.BAD_REQUEST, "Only a trip in progress can be completed");
        }

        trip.setStatus("COMPLETED");
        trip.setCompletedAt(LocalDateTime.now());
        tripRepository.save(trip);

        List<Booking> riders = bookingRepository.findByTripIdAndStatus(id, "CONFIRMED");
        for (Booking b : riders) {
            notifications.send(b.getPassenger(), "TRIP_COMPLETED", "Trip completed",
                    NotificationService.route(trip) + " is complete. Rate your driver from My rides",
                    trip.getId());
        }
        if (!riders.isEmpty()) {
            notifications.send(trip.getDriver(), "TRIP_COMPLETED", "Trip completed",
                    "Mark who rode with you, then rate your passengers", trip.getId());
        }

        return ResponseEntity.ok(TripController.toResponse(trip));
    }

    @PostMapping("/api/bookings/{id}/attendance")
    @Transactional
    public ResponseEntity<?> attendance(@PathVariable Long id,
                                        @RequestBody Map<String, String> body,
                                        Authentication authentication) {

        Optional<User> me = userRepository.findByUniversityEmail(authentication.getName());
        if (me.isEmpty()) {
            return error(HttpStatus.UNAUTHORIZED, "User not found");
        }

        String value = body.get("status") == null ? "" : body.get("status").trim().toUpperCase();
        if (!value.equals("PICKED_UP") && !value.equals("NO_SHOW")) {
            return error(HttpStatus.BAD_REQUEST, "status must be PICKED_UP or NO_SHOW");
        }

        Optional<Booking> bookingOpt = bookingRepository.findById(id);
        if (bookingOpt.isEmpty()) {
            return error(HttpStatus.NOT_FOUND, "Booking not found");
        }
        Booking booking = bookingOpt.get();
        Trip trip = booking.getTrip();

        if (!trip.getDriver().getId().equals(me.get().getId())) {
            return error(HttpStatus.FORBIDDEN, "This is not your trip");
        }
        if (!"IN_PROGRESS".equals(trip.getStatus()) && !"COMPLETED".equals(trip.getStatus())) {
            return error(HttpStatus.BAD_REQUEST, "The trip has not started yet");
        }
        if (!"CONFIRMED".equals(booking.getStatus())) {
            return error(HttpStatus.BAD_REQUEST, "Only accepted passengers can be marked");
        }

        String previous = booking.getAttendance();
        User passenger = booking.getPassenger();
        if (value.equals("NO_SHOW") && !"NO_SHOW".equals(previous)) {
            passenger.setNoShowCount(passenger.getNoShowCount() + 1);
        } else if (!value.equals("NO_SHOW") && "NO_SHOW".equals(previous)) {
            passenger.setNoShowCount(Math.max(0, passenger.getNoShowCount() - 1));
        }

        booking.setAttendance(value);
        bookingRepository.save(booking);
        userRepository.save(passenger);

        return ResponseEntity.ok(BookingController.toTripBooking(booking));
    }
}