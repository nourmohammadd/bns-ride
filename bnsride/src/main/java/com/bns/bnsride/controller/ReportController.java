package com.bns.bnsride.controller;

import com.bns.bnsride.model.Booking;
import com.bns.bnsride.model.Report;
import com.bns.bnsride.model.Trip;
import com.bns.bnsride.model.User;
import com.bns.bnsride.repository.BookingRepository;
import com.bns.bnsride.repository.ReportRepository;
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
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * A rider or a driver reports the other person of one of their trips.
 * The app only sends the booking: who is reported and which trip are worked out here,
 * so a report can never name a stranger.
 */
@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private static final Set<String> ABOUT_DRIVER = Set.of(
            "UNSAFE_DRIVING", "HARASSMENT", "NO_SHOW", "WRONG_VEHICLE", "FAKE_INFO", "OTHER");
    private static final Set<String> ABOUT_PASSENGER = Set.of(
            "NO_SHOW", "LATE", "HARASSMENT", "CAR_DAMAGE", "DISRUPTIVE",
            "EXTRA_PASSENGER", "FAKE_INFO", "OTHER");

    private static final int MAX_PER_DAY = 5;
    private static final int MAX_DETAILS = 500;

    public record ReportRequest(Long bookingId, String category, String details) {
    }

    private final ReportRepository reports;
    private final BookingRepository bookings;
    private final UserRepository users;

    public ReportController(ReportRepository reports, BookingRepository bookings, UserRepository users) {
        this.reports = reports;
        this.bookings = bookings;
        this.users = users;
    }

    private static ResponseEntity<?> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(Map.of("error", message));
    }

    @PostMapping
    @Transactional
    public ResponseEntity<?> create(@RequestBody(required = false) ReportRequest req,
                                    Authentication authentication) {
        Optional<User> meOpt = users.findByUniversityEmail(authentication.getName());
        if (meOpt.isEmpty()) return error(HttpStatus.UNAUTHORIZED, "User not found");
        User me = meOpt.get();

        if (req == null || req.bookingId() == null) {
            return error(HttpStatus.BAD_REQUEST, "Missing trip");
        }
        String category = req.category() == null ? "" : req.category().trim().toUpperCase(Locale.ROOT);
        
        String details = req.details() == null ? "" : req.details().trim();
        if (details.length() > MAX_DETAILS) {
            return error(HttpStatus.BAD_REQUEST, "The description must be at most " + MAX_DETAILS + " characters");
        }
        if ("OTHER".equals(category) && details.length() < 10) {
            return error(HttpStatus.BAD_REQUEST, "Please describe what happened (at least 10 characters)");
        }

        Optional<Booking> found = bookings.findById(req.bookingId());
        if (found.isEmpty()) return error(HttpStatus.NOT_FOUND, "Trip not found");
        Booking booking = found.get();
        Trip trip = booking.getTrip();

        boolean iAmDriver = trip.getDriver().getId().equals(me.getId());
        boolean iAmPassenger = booking.getPassenger().getId().equals(me.getId());
        if (!iAmDriver && !iAmPassenger) {
            return error(HttpStatus.FORBIDDEN, "You can only report someone you shared a trip with");
        }
        User other = iAmDriver ? booking.getPassenger() : trip.getDriver();
        Set<String> allowed = iAmDriver ? ABOUT_PASSENGER : ABOUT_DRIVER;
        if (!allowed.contains(category)) {
            return error(HttpStatus.BAD_REQUEST, "Choose what happened");
        }

        if (reports.countByReporterIdAndCreatedAtAfter(me.getId(), LocalDateTime.now().minusDays(1)) >= MAX_PER_DAY) {
            return error(HttpStatus.TOO_MANY_REQUESTS, "You have sent too many reports today. Please try again tomorrow");
        }
        if (reports.existsByReporterIdAndBookingIdAndStatus(me.getId(), booking.getId(), "OPEN")) {
            return error(HttpStatus.BAD_REQUEST, "You already have an open report about this trip. We are looking into it");
        }

        Report r = new Report();
        r.setReporter(me);
        r.setReported(other);
        r.setTrip(trip);
        r.setBookingId(booking.getId());
        r.setCategory(category);
        r.setDetails(details.isEmpty() ? null : details);
        reports.save(r);

        return ResponseEntity.ok(Map.of("ok", true, "id", r.getId()));
    }
}