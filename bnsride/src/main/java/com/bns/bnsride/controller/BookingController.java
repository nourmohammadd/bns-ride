package com.bns.bnsride.controller;

import com.bns.bnsride.dto.BookingLocationRequest;
import com.bns.bnsride.dto.BookingResponse;
import com.bns.bnsride.dto.TripBookingResponse;
import com.bns.bnsride.dto.TripResponse;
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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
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
    private final NotificationService notifications;
    private final com.bns.bnsride.commute.CommuteGuard commute;
    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;
    // Google Maps (added). Field-injected so the existing constructor (and tests using it) stay unchanged.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.bns.bnsride.maps.TripGeoService tripGeo;

    public BookingController(TripRepository tripRepository,
                             UserRepository userRepository,
                             BookingRepository bookingRepository,
                             NotificationService notifications, com.bns.bnsride.commute.CommuteGuard commute) {
        this.commute = commute;
        this.tripRepository = tripRepository;
        this.userRepository = userRepository;
        this.bookingRepository = bookingRepository;
        this.notifications = notifications;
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
                b.getMeeting(),
                TripController.toResponse(b.getTrip()),
                b.getPickupLatitude(),
                b.getPickupLongitude(),
                b.getPickupLabel(),
                b.getDropoffLatitude(),
                b.getDropoffLongitude(),
                b.getDropoffLabel(),
                b.getRequestedPickupTime() == null ? null : b.getRequestedPickupTime().toString()
        );
    }

    static TripBookingResponse toTripBooking(Booking b) {
        User p = b.getPassenger();
        return new TripBookingResponse(
                b.getId(),
                b.getStatus(),
                p.getFullName(),
                b.getCreatedAt().toString(),
                b.getAttendance(),
                p.getId(),
                p.averageRating(),
                p.getRatingCount(),
                p.getNoShowCount(), b.getMeeting(),
                b.getPickupLatitude(),
                b.getPickupLongitude(),
                b.getPickupLabel(),
                b.getDropoffLatitude(),
                b.getDropoffLongitude(),
                b.getDropoffLabel(),
                b.getRequestedPickupTime() == null ? null : b.getRequestedPickupTime().toString()
        );
    }

    private static ResponseEntity<?> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(Map.of("error", message));
    }

    // ---------------- passenger: search ----------------

    @GetMapping("/api/trips/search")
    public ResponseEntity<?> search(@RequestParam(required = false) Long universityId,
                                    @RequestParam(required = false) String direction,
                                    @RequestParam(required = false) String date,
                                    Authentication authentication) {

        Optional<User> found = userRepository.findByUniversityEmail(authentication.getName());
        if (found.isEmpty()) {
            return error(HttpStatus.UNAUTHORIZED, "User not found");
        }
        User me = found.get();

        String dir = null;
        if (direction != null && !direction.isBlank()) {
            dir = direction.trim().toUpperCase();
            if (!dir.equals("TO_UNIVERSITY") && !dir.equals("FROM_UNIVERSITY")) {
                return error(HttpStatus.BAD_REQUEST,
                        "direction must be TO_UNIVERSITY or FROM_UNIVERSITY");
            }
        }

        LocalDate day = null;
        if (date != null && !date.isBlank()) {
            try {
                day = LocalDate.parse(date.trim());
            } catch (DateTimeParseException e) {
                return error(HttpStatus.BAD_REQUEST, "date must look like 2026-10-25");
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
                .filter(t -> !bookingRepository.existsByTripIdAndPassengerId(t.getId(), me.getId()))
                .filter(t -> universityId == null
                        || (t.getUniversity() != null
                        && t.getUniversity().getId().equals(universityId)))
                .filter(t -> t.getCommuteKey() == null)
                .filter(t -> !t.isInstant())   // added: instant rides are found through Ride now only
                .filter(t -> wantedDir == null || directionOf(t).equals(wantedDir))
                .filter(t -> wantedDay == null
                        || t.getDepartureTime().toLocalDate().equals(wantedDay))
                .map(TripController::toResponse)
                .toList();

        return ResponseEntity.ok(result);
    }

    // ---------------- passenger: request a seat ----------------

    @PostMapping("/api/trips/{id}/book")
    @Transactional
    public ResponseEntity<?> book(@PathVariable Long id,
                                  @RequestBody(required = false) BookingLocationRequest location,
                                  Authentication authentication) {

        Optional<User> found = userRepository.findByUniversityEmail(authentication.getName());
        if (found.isEmpty()) {
            return error(HttpStatus.UNAUTHORIZED, "User not found");
        }
        User me = found.get();

        Optional<Trip> tripOpt = tripRepository.findByIdForUpdate(id);
        if (tripOpt.isEmpty()) {
            return error(HttpStatus.NOT_FOUND, "Trip not found");
        }
        Trip trip = tripOpt.get();

        if (trip.getCommuteKey() != null) {
            return error(HttpStatus.BAD_REQUEST, "Request this ride from your weekly suggestions");
        }
        // added: instant rides keep their own request flow (/api/rides/instant/{id}/request)
        if (trip.isInstant()) {
            return error(HttpStatus.BAD_REQUEST, "This is an instant ride. Request it from Ride now");
        }
        // added: optional pickup / drop-off chosen on the map
        com.bns.bnsride.maps.TripGeoService.BookingLocation where = null;
        if (tripGeo != null) {
            try {
                where = tripGeo.parse(location);
            } catch (IllegalArgumentException e) {
                return error(HttpStatus.BAD_REQUEST, e.getMessage());
            }
        }
        return requestSeat(trip, me, tripGeo == null ? null : tripGeo.meetingText(trip, where), where);
    }

    public ResponseEntity<?> requestSeat(Trip trip, User me, String meeting) {
        return requestSeat(trip, me, meeting, null);
    }

    // added overload: same rules as before, and also stores the map location when there is one
    public ResponseEntity<?> requestSeat(Trip trip, User me, String meeting,
                                         com.bns.bnsride.maps.TripGeoService.BookingLocation where) {
        if (trip.getDriver().getId().equals(me.getId())) {
            return error(HttpStatus.BAD_REQUEST, "You cannot book your own trip");
        }
        if (!"OPEN".equals(trip.getStatus())
                || !trip.getDepartureTime().isAfter(LocalDateTime.now())) {
            return error(HttpStatus.BAD_REQUEST, "This trip is no longer available");
        }
        if (trip.isFemaleOnly() && !isFemale(me)) {
            return error(HttpStatus.FORBIDDEN, "This trip is for female passengers only");
        }
        if (trip.getAvailableSeats() < 1) {
            return error(HttpStatus.BAD_REQUEST, "No seats left on this trip");
        }
        if (bookingRepository.existsByTripIdAndPassengerId(trip.getId(), me.getId())) {
            return error(HttpStatus.BAD_REQUEST, "You already requested this trip");
        }

        Booking booking = new Booking();
        booking.setTrip(trip);
        booking.setPassenger(me);
        booking.setMeeting(meeting);
        if (where != null) where.applyTo(booking);   // added
        booking.setStatus("PENDING");
        bookingRepository.save(booking);

        notifications.send(trip.getDriver(), "REQUEST_RECEIVED", "New seat request",
                me.getFullName() + " requested a seat on " + NotificationService.route(trip) + (meeting == null ? "" : ". " + meeting),
                trip.getId());

        return ResponseEntity.ok(toResponse(booking));
    }

    @GetMapping("/api/bookings/mine")
    public ResponseEntity<?> myBookings(Authentication authentication) {

        Optional<User> found = userRepository.findByUniversityEmail(authentication.getName());
        if (found.isEmpty()) {
            return error(HttpStatus.UNAUTHORIZED, "User not found");
        }

        List<BookingResponse> list = bookingRepository
                .findByPassengerIdOrderByCreatedAtDesc(found.get().getId())
                .stream()
                .map(BookingController::toResponse)
                .toList();

        return ResponseEntity.ok(list);
    }

    // ---------------- passenger: cancel own booking ----------------

    @PostMapping("/api/bookings/{id}/cancel")
    @Transactional
    public ResponseEntity<?> cancelBooking(@PathVariable Long id, Authentication authentication) {

        Optional<User> found = userRepository.findByUniversityEmail(authentication.getName());
        if (found.isEmpty()) {
            return error(HttpStatus.UNAUTHORIZED, "User not found");
        }
        User me = found.get();

        Optional<Booking> bookingOpt = bookingRepository.findById(id);
        if (bookingOpt.isEmpty()) {
            return error(HttpStatus.NOT_FOUND, "Booking not found");
        }
        Booking booking = bookingOpt.get();

        if (!booking.getPassenger().getId().equals(me.getId())) {
            return error(HttpStatus.FORBIDDEN, "This is not your booking");
        }

        Optional<Trip> tripOpt = tripRepository.findByIdForUpdate(booking.getTrip().getId());
        if (tripOpt.isEmpty()) {
            return error(HttpStatus.NOT_FOUND, "Trip not found");
        }
        Trip trip = tripOpt.get();
        entityManager.refresh(booking, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);

        String status = booking.getStatus();
        if (!"PENDING".equals(status) && !"CONFIRMED".equals(status)) {
            return error(HttpStatus.BAD_REQUEST, "This booking cannot be cancelled");
        }
        if (!trip.getDepartureTime().isAfter(LocalDateTime.now())) {
            return error(HttpStatus.BAD_REQUEST, "The trip already started");
        }

        if ("CONFIRMED".equals(status)) {
            trip.setAvailableSeats(
                    Math.min(trip.getTotalSeats(), trip.getAvailableSeats() + 1));
            if ("FULL".equals(trip.getStatus())) {
                trip.setStatus("OPEN");
            }
            tripRepository.save(trip);
        }

        booking.setStatus("CANCELLED");
        bookingRepository.save(booking);

        notifications.send(trip.getDriver(), "BOOKING_CANCELLED", "Booking cancelled",
                me.getFullName() + " cancelled their seat on " + NotificationService.route(trip),
                trip.getId());

        return ResponseEntity.ok(toResponse(booking));
    }

    // ---------------- driver: cancel own trip ----------------

    @PostMapping("/api/trips/{id}/cancel")
    @Transactional
    public ResponseEntity<?> cancelTrip(@PathVariable Long id, Authentication authentication) {

        Optional<User> found = userRepository.findByUniversityEmail(authentication.getName());
        if (found.isEmpty()) {
            return error(HttpStatus.UNAUTHORIZED, "User not found");
        }
        User me = found.get();

        Optional<Trip> tripOpt = tripRepository.findByIdForUpdate(id);
        if (tripOpt.isEmpty()) {
            return error(HttpStatus.NOT_FOUND, "Trip not found");
        }
        Trip trip = tripOpt.get();

        if (!trip.getDriver().getId().equals(me.getId())) {
            return error(HttpStatus.FORBIDDEN, "This is not your trip");
        }
        if (!"OPEN".equals(trip.getStatus()) && !"FULL".equals(trip.getStatus())) {
            return error(HttpStatus.BAD_REQUEST, "This trip cannot be cancelled");
        }
        if (!trip.getDepartureTime().isAfter(LocalDateTime.now())) {
            return error(HttpStatus.BAD_REQUEST, "The trip already started");
        }

        trip.setStatus("CANCELLED");
        tripRepository.save(trip);

        for (Booking b : bookingRepository.findByTripIdOrderByCreatedAtAsc(trip.getId())) {
            if ("PENDING".equals(b.getStatus()) || "CONFIRMED".equals(b.getStatus())) {
                b.setStatus("CANCELLED");
                bookingRepository.save(b);
                notifications.send(b.getPassenger(), "TRIP_CANCELLED", "Trip cancelled",
                        "The driver cancelled " + NotificationService.route(trip), trip.getId());
            }
        }

        return ResponseEntity.ok(TripController.toResponse(trip));
    }

    // ---------------- driver: see requests, accept, reject ----------------

    @GetMapping("/api/trips/{id}/bookings")
    public ResponseEntity<?> tripBookings(@PathVariable Long id, Authentication authentication) {

        Optional<User> found = userRepository.findByUniversityEmail(authentication.getName());
        if (found.isEmpty()) {
            return error(HttpStatus.UNAUTHORIZED, "User not found");
        }

        Optional<Trip> tripOpt = tripRepository.findById(id);
        if (tripOpt.isEmpty()) {
            return error(HttpStatus.NOT_FOUND, "Trip not found");
        }
        if (!tripOpt.get().getDriver().getId().equals(found.get().getId())) {
            return error(HttpStatus.FORBIDDEN, "This is not your trip");
        }

        List<TripBookingResponse> list = bookingRepository
                .findByTripIdOrderByCreatedAtAsc(id)
                .stream()
                .map(BookingController::toTripBooking)
                .toList();

        return ResponseEntity.ok(list);
    }

    @PostMapping("/api/bookings/{id}/accept")
    @Transactional
    public ResponseEntity<?> accept(@PathVariable Long id, Authentication authentication) {
        return decide(id, authentication, true);
    }

    @PostMapping("/api/bookings/{id}/reject")
    @Transactional
    public ResponseEntity<?> reject(@PathVariable Long id, Authentication authentication) {
        return decide(id, authentication, false);
    }

    private ResponseEntity<?> decide(Long bookingId, Authentication authentication, boolean accept) {

        Optional<User> found = userRepository.findByUniversityEmail(authentication.getName());
        if (found.isEmpty()) {
            return error(HttpStatus.UNAUTHORIZED, "User not found");
        }
        User me = found.get();

        Optional<Booking> bookingOpt = bookingRepository.findById(bookingId);
        if (bookingOpt.isEmpty()) {
            return error(HttpStatus.NOT_FOUND, "Booking not found");
        }
        Booking booking = bookingOpt.get();

        Optional<Trip> tripOpt = tripRepository.findByIdForUpdate(booking.getTrip().getId());
        if (tripOpt.isEmpty()) {
            return error(HttpStatus.NOT_FOUND, "Trip not found");
        }
        Trip trip = tripOpt.get();
        entityManager.refresh(booking, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);

        if (!trip.getDriver().getId().equals(me.getId())) {
            return error(HttpStatus.FORBIDDEN, "This is not your trip");
        }
        if (!"PENDING".equals(booking.getStatus())) {
            return error(HttpStatus.BAD_REQUEST, "This request was already handled");
        }

        if (!accept) {
            booking.setStatus("REJECTED");
            bookingRepository.save(booking);

            notifications.send(booking.getPassenger(), "REQUEST_REJECTED", "Request declined",
                    "Your request for " + NotificationService.route(trip) + " was declined",
                    trip.getId());

            return ResponseEntity.ok(toTripBooking(booking));
        }

        if (trip.getAvailableSeats() < 1) {
            return error(HttpStatus.BAD_REQUEST, "No seats left on this trip");
        }

        if (!"OPEN".equals(trip.getStatus()) || !trip.getDepartureTime().isAfter(LocalDateTime.now()) || !commute.valid(trip, booking)) {
            return error(HttpStatus.CONFLICT, "The trip or timetable changed. Please review the request.");
        }
        booking.setStatus("CONFIRMED");
        bookingRepository.save(booking);

        notifications.send(booking.getPassenger(), "REQUEST_ACCEPTED", "Request accepted",
                "You are in! " + NotificationService.route(trip) + ", departs "
                        + trip.getDepartureTime().toString().replace('T', ' '),
                trip.getId());

        trip.setAvailableSeats(trip.getAvailableSeats() - 1);
        if (trip.getAvailableSeats() == 0) {
            trip.setStatus("FULL");
            for (Booking other : bookingRepository.findByTripIdAndStatus(trip.getId(), "PENDING")) {
                other.setStatus("REJECTED");
                bookingRepository.save(other);

                notifications.send(other.getPassenger(), "REQUEST_REJECTED", "Request declined",
                        NotificationService.route(trip) + " is now full", trip.getId());
            }
        }
        tripRepository.save(trip);

        return ResponseEntity.ok(toTripBooking(booking));
    }
}
