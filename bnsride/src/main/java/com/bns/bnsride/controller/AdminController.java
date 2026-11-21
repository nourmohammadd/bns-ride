package com.bns.bnsride.controller;

import com.bns.bnsride.model.AuditLog;
import com.bns.bnsride.model.Booking;
import com.bns.bnsride.model.DriverDocument;
import com.bns.bnsride.model.Rating;
import com.bns.bnsride.model.Report;
import com.bns.bnsride.model.Trip;
import com.bns.bnsride.model.University;
import com.bns.bnsride.model.User;
import com.bns.bnsride.repository.AuditLogRepository;
import com.bns.bnsride.repository.BookingRepository;
import com.bns.bnsride.repository.DriverDocumentRepository;
import com.bns.bnsride.repository.RatingRepository;
import com.bns.bnsride.repository.ReportRepository;
import com.bns.bnsride.repository.TripRepository;
import com.bns.bnsride.repository.UniversityRepository;
import com.bns.bnsride.repository.UserRepository;
import com.bns.bnsride.service.AuditService;
import com.bns.bnsride.service.NotificationService;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private static final int LIMIT = 200;
    private static final int MIN_REASON = 5;
    private static final int MAX_REASON = 300;

    // these cannot identify a university, so they are never accepted as a domain
    private static final Set<String> PUBLIC_MAIL = Set.of(
            "gmail.com", "googlemail.com", "hotmail.com", "outlook.com", "live.com",
            "yahoo.com", "icloud.com", "me.com", "aol.com", "protonmail.com", "proton.me");

    private static final Pattern DOMAIN = Pattern.compile(
            "^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+$");

    private final UserRepository userRepository;
    private final UniversityRepository universityRepository;
    private final TripRepository tripRepository;
    private final BookingRepository bookingRepository;
    private final RatingRepository ratingRepository;
    private final AuditLogRepository auditLogRepository;
    private final DriverDocumentRepository documentRepository;
    private final ReportRepository reportRepository;
    private final AuditService auditService;
    private final NotificationService notifications;

    public AdminController(UserRepository userRepository,
                           UniversityRepository universityRepository,
                           TripRepository tripRepository,
                           BookingRepository bookingRepository,
                           RatingRepository ratingRepository,
                           AuditLogRepository auditLogRepository,
                           DriverDocumentRepository documentRepository,
                           ReportRepository reportRepository,
                           AuditService auditService,
                           NotificationService notifications) {
        this.userRepository = userRepository;
        this.universityRepository = universityRepository;
        this.tripRepository = tripRepository;
        this.bookingRepository = bookingRepository;
        this.ratingRepository = ratingRepository;
        this.auditLogRepository = auditLogRepository;
        this.documentRepository = documentRepository;
        this.reportRepository = reportRepository;
        this.auditService = auditService;
        this.notifications = notifications;
    }

    // ---------------- response shapes ----------------

    public record StatsResponse(long users, long drivers, long passengers, long suspended,
                                long newUsersWeek, long trips, Map<String, Long> tripsByStatus,
                                long bookings, Map<String, Long> bookingsByStatus,
                                long universities, long activeUniversities,
                                long ratings, Double ratingAverage, long noShows) {
    }

    public record UniversityBody(String name, String city, String emailDomain, Boolean active) {
    }

    public record UniversityRow(Long id, String name, String city, String emailDomain,
                                boolean active, long users) {
    }

    public record UserRow(Long id, String fullName, String email, String role,
                          String universityName, Long universityId, String status,
                          boolean verified, String phone, String createdAt,
                          Double ratingAverage, int ratingCount, int noShows) {
    }

    public record UsersPage(long total, List<UserRow> items) {
    }

    public record AuditRow(Long id, String admin, String action, String targetType,
                           Long targetId, String details, String createdAt) {
    }

    public record DocBrief(Long id, String type, String status, String level,
                           String expiryDate, String number) {
    }

    public record IncidentBrief(Long id, String category, String status, String reporter,
                                String createdAt) {
    }

    public record RatingBrief(int score, String comment, String rater, String createdAt) {
    }

    public record UserDetail(UserRow user, String suspendedReason, String suspendedAt,
                             long tripsPosted, long tripsCompleted, long bookings,
                             long bookingsConfirmed, List<AuditRow> history,
                             List<DocBrief> documents, long incidentsAgainst,
                             List<IncidentBrief> incidents, long incidentsFiled,
                             List<RatingBrief> recentRatings) {
    }

    public record ActionResult(UserRow user, int tripsCancelled, int bookingsCancelled) {
    }

    public record TripRow(Long id, String fromLocation, String toLocation, String departureTime,
                          String status, int totalSeats, int availableSeats, boolean femaleOnly,
                          String direction, String universityName, Long driverId,
                          String driverName, long activeBookings) {
    }

    public record TripsPage(long total, List<TripRow> items) {
    }

    // ---------------- helpers ----------------

    private static ResponseEntity<?> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(Map.of("error", message));
    }

    private Optional<User> adminOf(Authentication authentication) {
        return userRepository.findByUniversityEmail(authentication.getName());
    }

    private static String reasonOf(Map<String, String> body) {
        if (body == null || body.get("reason") == null) return "";
        return body.get("reason").trim();
    }

    private static String reasonError(String reason) {
        if (reason.length() < MIN_REASON) {
            return "Please write a reason (at least " + MIN_REASON + " characters)";
        }
        if (reason.length() > MAX_REASON) {
            return "The reason must be at most " + MAX_REASON + " characters";
        }
        return null;
    }

    private static UserRow toRow(User u) {
        University un = u.getUniversity();
        return new UserRow(
                u.getId(), u.getFullName(), u.getUniversityEmail(), u.getRole(),
                un == null ? null : un.getName(),
                un == null ? null : un.getId(),
                u.isSuspended() ? "SUSPENDED" : "ACTIVE",
                u.isVerified(), u.getPhone(),
                u.getCreatedAt() == null ? null : u.getCreatedAt().toString(),
                u.averageRating(), u.getRatingCount(), u.getNoShowCount());
    }

    private static UniversityRow toUni(University u, long users) {
        return new UniversityRow(u.getId(), u.getName(), u.getCity(),
                u.getEmailDomain(), u.isActive(), users);
    }

    private static AuditRow toAudit(AuditLog a) {
        return new AuditRow(a.getId(), a.getAdmin().getFullName(), a.getAction(),
                a.getTargetType(), a.getTargetId(), a.getDetails(), a.getCreatedAt().toString());
    }

    private static boolean notStarted(Trip t, LocalDateTime now) {
        return ("OPEN".equals(t.getStatus()) || "FULL".equals(t.getStatus()))
                && t.getDepartureTime().isAfter(now);
    }

    // ---------------- dashboard ----------------

    @GetMapping("/stats")
    public StatsResponse stats() {
        List<User> users = userRepository.findAll();
        LocalDateTime weekAgo = LocalDateTime.now().minusDays(7);

        List<Trip> trips = tripRepository.findAll();
        List<Booking> bookings = bookingRepository.findAll();
        List<University> universities = universityRepository.findAll();

        OptionalDouble avg = ratingRepository.findAll().stream()
                .mapToInt(Rating::getScore).average();

        return new StatsResponse(
                users.size(),
                users.stream().filter(u -> "DRIVER".equals(u.getRole())).count(),
                users.stream().filter(u -> "PASSENGER".equals(u.getRole())).count(),
                users.stream().filter(User::isSuspended).count(),
                users.stream().filter(u -> u.getCreatedAt() != null
                        && u.getCreatedAt().isAfter(weekAgo)).count(),
                trips.size(),
                trips.stream().collect(Collectors.groupingBy(
                        Trip::getStatus, TreeMap::new, Collectors.counting())),
                bookings.size(),
                bookings.stream().collect(Collectors.groupingBy(
                        Booking::getStatus, TreeMap::new, Collectors.counting())),
                universities.size(),
                universities.stream().filter(University::isActive).count(),
                ratingRepository.count(),
                avg.isPresent() ? Math.round(avg.getAsDouble() * 10) / 10.0 : null,
                users.stream().mapToLong(User::getNoShowCount).sum());
    }

    // ---------------- universities ----------------

    @GetMapping("/universities")
    public List<UniversityRow> universities() {
        Map<Long, Long> counts = userRepository.findAll().stream()
                .filter(u -> u.getUniversity() != null)
                .collect(Collectors.groupingBy(u -> u.getUniversity().getId(), Collectors.counting()));

        return universityRepository.findAll(Sort.by("name")).stream()
                .map(u -> toUni(u, counts.getOrDefault(u.getId(), 0L)))
                .toList();
    }

    @PostMapping("/universities")
    @Transactional
    public ResponseEntity<?> createUniversity(@RequestBody UniversityBody body,
                                              Authentication authentication) {
        Optional<User> admin = adminOf(authentication);
        if (admin.isEmpty()) return error(HttpStatus.UNAUTHORIZED, "User not found");
        University u = new University();
        u.setActive(true);
        return saveUniversity(u, body, admin.get(), true);
    }

    @PutMapping("/universities/{id}")
    @Transactional
    public ResponseEntity<?> updateUniversity(@PathVariable Long id,
                                              @RequestBody UniversityBody body,
                                              Authentication authentication) {
        Optional<User> admin = adminOf(authentication);
        if (admin.isEmpty()) return error(HttpStatus.UNAUTHORIZED, "User not found");
        Optional<University> found = universityRepository.findById(id);
        if (found.isEmpty()) return error(HttpStatus.NOT_FOUND, "University not found");
        return saveUniversity(found.get(), body, admin.get(), false);
    }

    private ResponseEntity<?> saveUniversity(University target, UniversityBody body,
                                             User admin, boolean creating) {
        if (body == null) return error(HttpStatus.BAD_REQUEST, "Missing data");

        String name = body.name() == null ? "" : body.name().trim();
        String city = body.city() == null ? "" : body.city().trim();
        if (name.length() < 2 || name.length() > 100) {
            return error(HttpStatus.BAD_REQUEST, "University name must be between 2 and 100 characters");
        }
        if (city.length() < 2 || city.length() > 60) {
            return error(HttpStatus.BAD_REQUEST, "City must be between 2 and 60 characters");
        }

        String domains;
        try {
            domains = normalizeDomains(body.emailDomain());
        } catch (IllegalArgumentException e) {
            return error(HttpStatus.BAD_REQUEST, e.getMessage());
        }

        for (University other : universityRepository.findAll()) {
            if (target.getId() != null && other.getId().equals(target.getId())) continue;
            if (other.getName().equalsIgnoreCase(name)) {
                return error(HttpStatus.BAD_REQUEST, "A university with this name already exists");
            }
            if (domains != null) {
                for (String d : domains.split(",")) {
                    if (other.emailDomainList().contains(d)) {
                        return error(HttpStatus.BAD_REQUEST,
                                "The domain " + d + " already belongs to " + other.getName());
                    }
                }
            }
        }

        String before = creating ? "" : describe(target) + " -> ";
        target.setName(name);
        target.setCity(city);
        target.setEmailDomain(domains);
        if (body.active() != null) target.setActive(body.active());
        universityRepository.save(target);

        auditService.log(admin, creating ? "UNIVERSITY_CREATED" : "UNIVERSITY_UPDATED",
                "UNIVERSITY", target.getId(), before + describe(target));

        long users = userRepository.findAll().stream()
                .filter(u -> u.getUniversity() != null
                        && u.getUniversity().getId().equals(target.getId()))
                .count();
        return ResponseEntity.ok(toUni(target, users));
    }

    private static String describe(University u) {
        return u.getName() + " | " + u.getCity()
                + " | domains: " + (u.getEmailDomain() == null ? "none" : u.getEmailDomain())
                + " | " + (u.isActive() ? "active" : "inactive");
    }

    private static String normalizeDomains(String raw) {
        if (raw == null || raw.isBlank()) return null;
        List<String> out = new ArrayList<>();
        for (String part : raw.split("[,\\s]+")) {
            String d = part.trim().toLowerCase();
            if (d.startsWith("@")) d = d.substring(1);
            if (d.isEmpty()) continue;
            if (!DOMAIN.matcher(d).matches()) {
                throw new IllegalArgumentException("Invalid email domain: " + d);
            }
            if (PUBLIC_MAIL.contains(d)) {
                throw new IllegalArgumentException(
                        d + " is a public email provider and cannot identify a university");
            }
            if (!out.contains(d)) out.add(d);
        }
        return out.isEmpty() ? null : String.join(",", out);
    }

    // ---------------- users ----------------

    @GetMapping("/users")
    public UsersPage users(@RequestParam(required = false) String q,
                           @RequestParam(required = false) String role,
                           @RequestParam(required = false) String status,
                           @RequestParam(required = false) Long universityId,
                           @RequestParam(required = false) String sort) {
        String needle = q == null ? "" : q.trim().toLowerCase();

        List<User> matched = userRepository.findAll(Sort.by(Sort.Direction.DESC, "id")).stream()
                .filter(u -> role == null || role.isBlank() || role.equalsIgnoreCase(u.getRole()))
                .filter(u -> status == null || status.isBlank()
                        || status.equalsIgnoreCase("SUSPENDED") == u.isSuspended())
                .filter(u -> universityId == null
                        || (u.getUniversity() != null && u.getUniversity().getId().equals(universityId)))
                .filter(u -> needle.isEmpty()
                        || u.getFullName().toLowerCase().contains(needle)
                        || u.getUniversityEmail().toLowerCase().contains(needle)
                        || (u.getPhone() != null && u.getPhone().contains(needle)))
                .sorted(userOrder(sort))
                .toList();

        return new UsersPage(matched.size(),
                matched.stream().limit(LIMIT).map(AdminController::toRow).toList());
    }

    // newest (default) | rating_low | no_shows
    private static Comparator<User> userOrder(String sort) {
        if ("rating_low".equals(sort)) {
            return Comparator.comparing((User u) -> u.averageRating() == null ? 99.0 : u.averageRating())
                    .thenComparing(User::getId, Comparator.reverseOrder());
        }
        if ("no_shows".equals(sort)) {
            return Comparator.comparingInt(User::getNoShowCount).reversed()
                    .thenComparing(User::getId, Comparator.reverseOrder());
        }
        return Comparator.comparing(User::getId, Comparator.reverseOrder());
    }

    @GetMapping("/users/{id}")
    public ResponseEntity<?> userDetail(@PathVariable Long id) {
        Optional<User> found = userRepository.findById(id);
        if (found.isEmpty()) return error(HttpStatus.NOT_FOUND, "User not found");
        User u = found.get();

        List<Trip> trips = tripRepository.findByDriverIdOrderByDepartureTimeDesc(id);
        List<Booking> bookings = bookingRepository.findByPassengerIdOrderByCreatedAtDesc(id);

        return ResponseEntity.ok(new UserDetail(
                toRow(u),
                u.getSuspendedReason(),
                u.getSuspendedAt() == null ? null : u.getSuspendedAt().toString(),
                trips.size(),
                trips.stream().filter(t -> "COMPLETED".equals(t.getStatus())).count(),
                bookings.size(),
                bookings.stream().filter(b -> "CONFIRMED".equals(b.getStatus())).count(),
                auditLogRepository.findTop10ByTargetTypeAndTargetIdOrderByCreatedAtDesc("USER", id)
                        .stream().map(AdminController::toAudit).toList(),
                documentsOf(id),
                reportRepository.countByReportedId(id),
                reportRepository.findTop5ByReportedIdOrderByIdDesc(id).stream()
                        .map(AdminController::toIncident).toList(),
                reportRepository.countByReporterId(id),
                ratingRepository.findAll().stream()
                        .filter(r -> r.getRatee().getId().equals(id))
                        .sorted(Comparator.comparing(Rating::getId).reversed())
                        .limit(5)
                        .map(r -> new RatingBrief(r.getScore(), r.getComment(),
                                r.getRater().getFullName(), r.getCreatedAt().toString()))
                        .toList()));
    }

    private List<DocBrief> documentsOf(Long userId) {
        List<DocBrief> out = new ArrayList<>();
        for (String type : List.of("DRIVING_LICENSE", "VEHICLE_LICENSE")) {
            documentRepository.findByUserIdAndTypeOrderByIdDesc(userId, type).stream().limit(2).forEach(d ->
                    out.add(new DocBrief(d.getId(), d.getType(), d.getStatus(), d.getLevel(),
                            d.getExpiryDate().toString(),
                            d.getPlateNumber() != null ? d.getPlateNumber() : d.getDocumentNumber())));
        }
        return out;
    }

    private static IncidentBrief toIncident(Report r) {
        return new IncidentBrief(r.getId(), r.getCategory(), r.getStatus(),
                r.getReporter().getFullName(), r.getCreatedAt().toString());
    }

    @PostMapping("/users/{id}/suspend")
    @Transactional
    public ResponseEntity<?> suspend(@PathVariable Long id,
                                     @RequestBody(required = false) Map<String, String> body,
                                     Authentication authentication) {
        Optional<User> adminOpt = adminOf(authentication);
        if (adminOpt.isEmpty()) return error(HttpStatus.UNAUTHORIZED, "User not found");
        User admin = adminOpt.get();

        String reason = reasonOf(body);
        String problem = reasonError(reason);
        if (problem != null) return error(HttpStatus.BAD_REQUEST, problem);

        Optional<User> found = userRepository.findById(id);
        if (found.isEmpty()) return error(HttpStatus.NOT_FOUND, "User not found");
        User target = found.get();

        if (target.getId().equals(admin.getId())) {
            return error(HttpStatus.BAD_REQUEST, "You cannot suspend your own account");
        }
        if ("ADMIN".equals(target.getRole())) {
            return error(HttpStatus.BAD_REQUEST, "Administrator accounts cannot be suspended here");
        }
        if (target.isSuspended()) {
            return error(HttpStatus.BAD_REQUEST, "This account is already suspended");
        }

        target.setStatus("SUSPENDED");
        target.setSuspendedReason(reason);
        target.setSuspendedAt(LocalDateTime.now());
        userRepository.save(target);

        int trips = cancelUpcomingTrips(target, "The driver's account was suspended.");
        int bookings = cancelUpcomingBookings(target);

        auditService.log(admin, "USER_SUSPENDED", "USER", target.getId(),
                reason + " | trips cancelled: " + trips + ", bookings cancelled: " + bookings);

        return ResponseEntity.ok(new ActionResult(toRow(target), trips, bookings));
    }

    @PostMapping("/users/{id}/activate")
    @Transactional
    public ResponseEntity<?> activate(@PathVariable Long id,
                                      @RequestBody(required = false) Map<String, String> body,
                                      Authentication authentication) {
        Optional<User> adminOpt = adminOf(authentication);
        if (adminOpt.isEmpty()) return error(HttpStatus.UNAUTHORIZED, "User not found");

        String note = reasonOf(body);
        if (note.length() > MAX_REASON) {
            return error(HttpStatus.BAD_REQUEST, "The note must be at most " + MAX_REASON + " characters");
        }

        Optional<User> found = userRepository.findById(id);
        if (found.isEmpty()) return error(HttpStatus.NOT_FOUND, "User not found");
        User target = found.get();

        if (!target.isSuspended()) {
            return error(HttpStatus.BAD_REQUEST, "This account is not suspended");
        }

        target.setStatus("ACTIVE");
        target.setSuspendedReason(null);
        target.setSuspendedAt(null);
        userRepository.save(target);

        auditService.log(adminOpt.get(), "USER_ACTIVATED", "USER", target.getId(), note);

        return ResponseEntity.ok(new ActionResult(toRow(target), 0, 0));
    }

    // upcoming trips of a suspended driver are cancelled, and their passengers notified
    private int cancelUpcomingTrips(User driver, String message) {
        int count = 0;
        LocalDateTime now = LocalDateTime.now();
        for (Trip t : tripRepository.findByDriverIdOrderByDepartureTimeDesc(driver.getId())) {
            if (notStarted(t, now)) {
                cancelTrip(t, message);
                count++;
            }
        }
        return count;
    }

    // upcoming bookings of a suspended passenger are released, seats go back, drivers notified
    private int cancelUpcomingBookings(User passenger) {
        int count = 0;
        LocalDateTime now = LocalDateTime.now();
        for (Booking b : bookingRepository.findByPassengerIdOrderByCreatedAtDesc(passenger.getId())) {
            if (!"PENDING".equals(b.getStatus()) && !"CONFIRMED".equals(b.getStatus())) continue;

            Trip t = tripRepository.findByIdForUpdate(b.getTrip().getId()).orElse(null);
            if (t == null || !notStarted(t, now)) continue;

            if ("CONFIRMED".equals(b.getStatus())) {
                t.setAvailableSeats(Math.min(t.getTotalSeats(), t.getAvailableSeats() + 1));
                if ("FULL".equals(t.getStatus())) t.setStatus("OPEN");
                tripRepository.save(t);
            }
            b.setStatus("CANCELLED");
            bookingRepository.save(b);

            notifications.send(t.getDriver(), "BOOKING_CANCELLED", "Booking cancelled",
                    passenger.getFullName() + " can no longer ride " + NotificationService.route(t),
                    t.getId());
            count++;
        }
        return count;
    }

    private void cancelTrip(Trip t, String message) {
        t.setStatus("CANCELLED");
        tripRepository.save(t);

        for (Booking b : bookingRepository.findByTripIdOrderByCreatedAtAsc(t.getId())) {
            if ("PENDING".equals(b.getStatus()) || "CONFIRMED".equals(b.getStatus())) {
                b.setStatus("CANCELLED");
                bookingRepository.save(b);
                notifications.send(b.getPassenger(), "TRIP_CANCELLED", "Trip cancelled",
                        NotificationService.route(t) + " was cancelled. " + message, t.getId());
            }
        }
    }

    // ---------------- trips ----------------

    @GetMapping("/trips")
    public TripsPage trips(@RequestParam(required = false) String status,
                           @RequestParam(required = false) String q) {
        String needle = q == null ? "" : q.trim().toLowerCase();

        Map<Long, Long> active = bookingRepository.findAll().stream()
                .filter(b -> "PENDING".equals(b.getStatus()) || "CONFIRMED".equals(b.getStatus()))
                .collect(Collectors.groupingBy(b -> b.getTrip().getId(), Collectors.counting()));

        List<Trip> matched = tripRepository
                .findAll(Sort.by(Sort.Direction.DESC, "departureTime")).stream()
                .filter(t -> status == null || status.isBlank() || status.equalsIgnoreCase(t.getStatus()))
                .filter(t -> needle.isEmpty()
                        || t.getFromLocation().toLowerCase().contains(needle)
                        || t.getToLocation().toLowerCase().contains(needle)
                        || t.getDriver().getFullName().toLowerCase().contains(needle))
                .toList();

        List<TripRow> items = matched.stream().limit(LIMIT).map(t -> new TripRow(
                t.getId(), t.getFromLocation(), t.getToLocation(),
                t.getDepartureTime().toString(), t.getStatus(),
                t.getTotalSeats(), t.getAvailableSeats(), t.isFemaleOnly(),
                t.getDirection() == null ? "TO_UNIVERSITY" : t.getDirection(),
                t.getUniversity() == null ? null : t.getUniversity().getName(),
                t.getDriver().getId(), t.getDriver().getFullName(),
                active.getOrDefault(t.getId(), 0L))).toList();

        return new TripsPage(matched.size(), items);
    }

    @PostMapping("/trips/{id}/cancel")
    @Transactional
    public ResponseEntity<?> cancelTripByAdmin(@PathVariable Long id,
                                               @RequestBody(required = false) Map<String, String> body,
                                               Authentication authentication) {
        Optional<User> adminOpt = adminOf(authentication);
        if (adminOpt.isEmpty()) return error(HttpStatus.UNAUTHORIZED, "User not found");

        String reason = reasonOf(body);
        String problem = reasonError(reason);
        if (problem != null) return error(HttpStatus.BAD_REQUEST, problem);

        Optional<Trip> found = tripRepository.findByIdForUpdate(id);
        if (found.isEmpty()) return error(HttpStatus.NOT_FOUND, "Trip not found");
        Trip trip = found.get();

        if (!"OPEN".equals(trip.getStatus()) && !"FULL".equals(trip.getStatus())) {
            return error(HttpStatus.BAD_REQUEST, "Only trips that have not started can be cancelled");
        }

        cancelTrip(trip, "It was cancelled by BNS Ride support.");
        notifications.send(trip.getDriver(), "TRIP_CANCELLED", "Trip cancelled by support",
                NotificationService.route(trip) + " was cancelled by BNS Ride support. Reason: " + reason,
                trip.getId());

        auditService.log(adminOpt.get(), "TRIP_CANCELLED", "TRIP", trip.getId(), reason);

        return ResponseEntity.ok(Map.of("ok", true));
    }

    // ---------------- audit log ----------------

    @GetMapping("/audit")
    public List<AuditRow> audit() {
        return auditLogRepository.findTop200ByOrderByCreatedAtDesc().stream()
                .map(AdminController::toAudit)
                .toList();
    }
}