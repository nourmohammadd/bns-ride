package com.bns.bnsride.controller;

import com.bns.bnsride.dto.RatingTargetResponse;
import com.bns.bnsride.model.Booking;
import com.bns.bnsride.model.Rating;
import com.bns.bnsride.model.Trip;
import com.bns.bnsride.model.User;
import com.bns.bnsride.repository.BookingRepository;
import com.bns.bnsride.repository.RatingRepository;
import com.bns.bnsride.repository.TripRepository;
import com.bns.bnsride.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

@RestController
public class RatingController {

    private static final int WINDOW_DAYS = 7;
    private static final int MAX_COMMENT = 300;

    private final TripRepository tripRepository;
    private final UserRepository userRepository;
    private final BookingRepository bookingRepository;
    private final RatingRepository ratingRepository;

    public RatingController(TripRepository tripRepository,
                            UserRepository userRepository,
                            BookingRepository bookingRepository,
                            RatingRepository ratingRepository) {
        this.tripRepository = tripRepository;
        this.userRepository = userRepository;
        this.bookingRepository = bookingRepository;
        this.ratingRepository = ratingRepository;
    }

    private static ResponseEntity<?> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(Map.of("error", message));
    }

    private record Eligibility(List<User> targets, HttpStatus status, String error) {
        static Eligibility ok(List<User> targets) {
            return new Eligibility(targets, null, null);
        }

        static Eligibility fail(HttpStatus status, String error) {
            return new Eligibility(List.of(), status, error);
        }

        boolean failed() {
            return error != null;
        }
    }

    // Who can `me` rate for this trip? Empty + error when rating is not allowed.
    private Eligibility eligibility(Trip trip, User me) {
        if (!"COMPLETED".equals(trip.getStatus())) {
            return Eligibility.fail(HttpStatus.BAD_REQUEST,
                    "You can rate once the trip is completed");
        }

        LocalDateTime done = trip.getCompletedAt() != null
                ? trip.getCompletedAt() : trip.getDepartureTime();
        if (LocalDateTime.now().isAfter(done.plusDays(WINDOW_DAYS))) {
            return Eligibility.fail(HttpStatus.BAD_REQUEST,
                    "The rating period for this trip has ended");
        }

        List<Booking> confirmed = bookingRepository.findByTripIdAndStatus(trip.getId(), "CONFIRMED");

        if (trip.getDriver().getId().equals(me.getId())) {
            List<User> riders = confirmed.stream()
                    .filter(b -> "PICKED_UP".equals(b.getAttendance()))
                    .map(Booking::getPassenger)
                    .toList();
            if (riders.isEmpty()) {
                return Eligibility.fail(HttpStatus.BAD_REQUEST,
                        "No passengers to rate. Mark who rode with you as picked up first");
            }
            return Eligibility.ok(riders);
        }

        boolean rode = confirmed.stream().anyMatch(b ->
                b.getPassenger().getId().equals(me.getId())
                        && !"NO_SHOW".equals(b.getAttendance()));
        if (!rode) {
            return Eligibility.fail(HttpStatus.FORBIDDEN,
                    "Only passengers who rode this trip can rate it");
        }
        return Eligibility.ok(List.of(trip.getDriver()));
    }

    @GetMapping("/api/trips/{id}/rating-targets")
    public ResponseEntity<?> targets(@PathVariable Long id, Authentication authentication) {

        Optional<User> found = userRepository.findByUniversityEmail(authentication.getName());
        if (found.isEmpty()) {
            return error(HttpStatus.UNAUTHORIZED, "User not found");
        }
        User me = found.get();

        Optional<Trip> tripOpt = tripRepository.findById(id);
        if (tripOpt.isEmpty()) {
            return error(HttpStatus.NOT_FOUND, "Trip not found");
        }
        Trip trip = tripOpt.get();

        Eligibility e = eligibility(trip, me);
        if (e.failed()) {
            return error(e.status(), e.error());
        }

        Map<Long, Rating> mine = ratingRepository.findByTripIdAndRaterId(id, me.getId())
                .stream()
                .collect(Collectors.toMap(r -> r.getRatee().getId(), Function.identity()));

        List<RatingTargetResponse> list = e.targets().stream().map(u -> {
            Rating r = mine.get(u.getId());
            boolean isDriver = u.getId().equals(trip.getDriver().getId());
            return new RatingTargetResponse(
                    u.getId(),
                    u.getFullName(),
                    isDriver ? "DRIVER" : "PASSENGER",
                    r != null,
                    r == null ? null : r.getScore());
        }).toList();

        return ResponseEntity.ok(list);
    }

    @PostMapping("/api/trips/{id}/ratings")
    @Transactional
    public ResponseEntity<?> rate(@PathVariable Long id,
                                  @RequestBody Map<String, Object> body,
                                  Authentication authentication) {

        Optional<User> found = userRepository.findByUniversityEmail(authentication.getName());
        if (found.isEmpty()) {
            return error(HttpStatus.UNAUTHORIZED, "User not found");
        }
        User me = found.get();

        Optional<Trip> tripOpt = tripRepository.findById(id);
        if (tripOpt.isEmpty()) {
            return error(HttpStatus.NOT_FOUND, "Trip not found");
        }
        Trip trip = tripOpt.get();

        Eligibility e = eligibility(trip, me);
        if (e.failed()) {
            return error(e.status(), e.error());
        }

        Object rawRatee = body.get("rateeId");
        Object rawScore = body.get("score");
        if (!(rawRatee instanceof Number) || !(rawScore instanceof Number)) {
            return error(HttpStatus.BAD_REQUEST, "rateeId and score are required");
        }
        final long rateeId = ((Number) rawRatee).longValue();
        final int score = ((Number) rawScore).intValue();
        if (score < 1 || score > 5) {
            return error(HttpStatus.BAD_REQUEST, "Score must be between 1 and 5");
        }

        String comment = body.get("comment") instanceof String s ? s.trim() : "";
        if (comment.length() > MAX_COMMENT) {
            return error(HttpStatus.BAD_REQUEST,
                    "Comment must be at most " + MAX_COMMENT + " characters");
        }

        User ratee = e.targets().stream()
                .filter(u -> u.getId().equals(rateeId))
                .findFirst()
                .orElse(null);
        if (ratee == null) {
            return error(HttpStatus.FORBIDDEN, "You cannot rate this person for this trip");
        }
        if (ratingRepository.existsByTripIdAndRaterIdAndRateeId(id, me.getId(), rateeId)) {
            return error(HttpStatus.BAD_REQUEST, "You already rated this person");
        }

        Rating rating = new Rating();
        rating.setTrip(trip);
        rating.setRater(me);
        rating.setRatee(ratee);
        rating.setScore(score);
        rating.setComment(comment.isEmpty() ? null : comment);
        ratingRepository.save(rating);

        ratee.setRatingCount(ratee.getRatingCount() + 1);
        ratee.setRatingTotal(ratee.getRatingTotal() + score);
        userRepository.save(ratee);

        return ResponseEntity.ok(Map.of("ok", true));
    }
}