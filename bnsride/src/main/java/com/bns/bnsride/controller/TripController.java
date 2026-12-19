package com.bns.bnsride.controller;

import com.bns.bnsride.dto.CreateTripRequest;
import com.bns.bnsride.dto.TripResponse;
import com.bns.bnsride.model.Trip;
import com.bns.bnsride.model.University;
import com.bns.bnsride.model.User;
import com.bns.bnsride.repository.TripRepository;
import com.bns.bnsride.repository.UniversityRepository;
import com.bns.bnsride.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.bns.bnsride.service.DriverVerificationService;
import com.bns.bnsride.maps.TripGeoService;

import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/trips")
public class TripController {

    private static final int MAX_SEATS = 8;
    private static final String TO_UNI = "TO_UNIVERSITY";
    private static final String FROM_UNI = "FROM_UNIVERSITY";

    private final TripRepository tripRepository;
    private final UserRepository userRepository;
    private final UniversityRepository universityRepository;
    private final DriverVerificationService verification;
    private final TripGeoService tripGeo;

    public TripController(TripRepository tripRepository,
                          UserRepository userRepository,
                          UniversityRepository universityRepository,
                          DriverVerificationService verification,
                          TripGeoService tripGeo) {
        this.tripRepository = tripRepository;
        this.userRepository = userRepository;
        this.universityRepository = universityRepository;
        this.verification = verification;
        this.tripGeo = tripGeo;
    }

    public static TripResponse toResponse(Trip t) {
        University u = t.getUniversity();
        String direction = t.getDirection() == null ? TO_UNI : t.getDirection();
        User d = t.getDriver();
        return new TripResponse(
                t.getId(),
                t.getFromLocation(),
                t.getToLocation(),
                t.getDepartureTime().toString(),
                t.getTotalSeats(),
                t.getAvailableSeats(),
                t.isFemaleOnly(),
                t.getStatus(),
                d.getFullName(),
                u == null ? null : u.getId(),
                u == null ? null : u.getName(),
                direction,
                d.getId(),
                d.averageRating(),
                d.getRatingCount(),
                t.rideTypeOrDefault(),
                t.hasRouteCoordinates(),
                t.getRouteDistanceMeters(),
                t.getRouteDurationSeconds()
        );
    }

    @PostMapping
    @Transactional
    public ResponseEntity<?> create(@RequestBody CreateTripRequest req, Authentication authentication) {

        Optional<User> found = userRepository.findByUniversityEmail(authentication.getName());
        if (found.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "User not found"));
        }
        User driver = found.get();

        String direction = req.getDirection() == null ? "" : req.getDirection().trim().toUpperCase();
        if (!direction.equals(TO_UNI) && !direction.equals(FROM_UNI)) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "direction must be TO_UNIVERSITY or FROM_UNIVERSITY"));
        }

        if (req.getUniversityId() == null) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Please choose a university"));
        }
        Optional<University> uniOpt = universityRepository
                .findById(req.getUniversityId())
                .filter(University::isActive);
        if (uniOpt.isEmpty()) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "University not found"));
        }
        University university = uniOpt.get();

        if (req.getOtherLocation() == null || req.getOtherLocation().isBlank()) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Location is required"));
        }

        // Google Maps (added): instant rides leave "in N minutes" by the server clock
        tripGeo.applyInstantDeparture(req);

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

        DriverVerificationService.GateResult gate =
        verification.checkCanDrive(driver, departure, req.getSeats());
        if (!gate.ok()) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", gate.message(), "code", gate.code()));
        }

        if (req.isFemaleOnly() && !"female".equalsIgnoreCase(driver.getGender())) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Only female drivers can offer female-only rides"));
        }

        // Google Maps (added): ride type + map locations; all optional for scheduled rides
        String mapsError = tripGeo.validate(req, driver, direction, departure);
        if (mapsError != null) {
            return ResponseEntity.badRequest().body(Map.of("error", mapsError));
        }

        String other = req.getOtherLocation().trim();

        userRepository.findByIdForUpdate(driver.getId());
        if (tripRepository.existsByDriverIdAndStatusInAndDepartureTimeBetween(
                driver.getId(), List.of("OPEN", "FULL", "IN_PROGRESS"),
                departure.minusMinutes(59), departure.plusMinutes(59))) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "You already have a trip around this time"));
        }

        Trip trip = new Trip();
        trip.setDriver(driver);
        trip.setUniversity(university);
        trip.setDirection(direction);
        if (direction.equals(TO_UNI)) {
            trip.setFromLocation(other);
            trip.setToLocation(university.getName());
        } else {
            trip.setFromLocation(university.getName());
            trip.setToLocation(other);
        }
        trip.setDepartureTime(departure);
        trip.setTotalSeats(req.getSeats());
        trip.setAvailableSeats(req.getSeats());
        trip.setFemaleOnly(req.isFemaleOnly());
        trip.setStatus("OPEN");
        tripGeo.apply(trip, req, university);        // added: coordinates + planned road route
        tripRepository.save(trip);
        tripGeo.afterSave(trip, req, driver);        // added: an instant ride starts sharing the driver's position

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
                .map(TripController::toResponse)
                .toList();

        return ResponseEntity.ok(trips);
    }
}