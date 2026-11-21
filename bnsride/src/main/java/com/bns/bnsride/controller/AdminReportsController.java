package com.bns.bnsride.controller;

import com.bns.bnsride.model.Booking;
import com.bns.bnsride.model.DriverDocument;
import com.bns.bnsride.model.Rating;
import com.bns.bnsride.model.Report;
import com.bns.bnsride.model.Trip;
import com.bns.bnsride.model.User;
import com.bns.bnsride.repository.BookingRepository;
import com.bns.bnsride.repository.DriverDocumentRepository;
import com.bns.bnsride.repository.RatingRepository;
import com.bns.bnsride.repository.ReportRepository;
import com.bns.bnsride.repository.TripRepository;
import com.bns.bnsride.repository.UserRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** Numbers for the admin "Reports" page, plus the small counters shown in the side menu. */
@RestController
@RequestMapping("/api/admin")
public class AdminReportsController {

    private static final int TOP = 15;

    public record Kpis(long newUsers, long tripsFinished, long tripsCompleted, long tripsCancelled,
                       Double completionRate, Double cancellationRate, long activeDrivers,
                       long bookings, long noShows, Double noShowRate,
                       long ratings, Double ratingAverage) {
    }

    public record PersonRow(Long id, String name, String email, String role, boolean suspended,
                            Double ratingAverage, int ratingCount, int noShows, long reports) {
    }

    public record LowRatingRow(Long id, int score, String comment, String rater, Long raterId,
                               String ratee, Long rateeId, String route, String createdAt) {
    }

    public record NoShowRow(Long bookingId, String passenger, Long passengerId, String driver,
                            Long driverId, String route, String departureTime) {
    }

    public record CancelRow(Long driverId, String name, long cancelled, long total, Double rate) {
    }

    public record ExpiringRow(Long id, String type, String driver, Long driverId,
                              String number, String expiryDate, long daysLeft) {
    }

    public record IncidentStats(long open, long inPeriod, Map<String, Long> byCategory,
                                List<PersonRow> mostReported) {
    }

    public record Insights(int days, String from, Kpis kpis,
                           Map<String, Long> tripsPerDay, Map<String, Long> signupsPerDay,
                           Map<String, Long> ratingDistribution,
                           List<PersonRow> lowRated, List<LowRatingRow> recentLowRatings,
                           List<PersonRow> noShowUsers, List<NoShowRow> recentNoShows,
                           List<CancelRow> cancellers, List<ExpiringRow> expiringDocuments,
                           IncidentStats incidents) {
    }

    public record Badges(long documentsWaiting, long documentsExpiring, long incidentsOpen) {
    }

    private final UserRepository users;
    private final TripRepository trips;
    private final BookingRepository bookings;
    private final RatingRepository ratings;
    private final DriverDocumentRepository documents;
    private final ReportRepository reports;

    public AdminReportsController(UserRepository users, TripRepository trips, BookingRepository bookings,
                                  RatingRepository ratings, DriverDocumentRepository documents,
                                  ReportRepository reports) {
        this.users = users;
        this.trips = trips;
        this.bookings = bookings;
        this.ratings = ratings;
        this.documents = documents;
        this.reports = reports;
    }

    private static Double pct(long part, long whole) {
        return whole == 0 ? null : Math.round(part * 1000.0 / whole) / 10.0;
    }

    private static PersonRow person(User u, Map<Long, Long> reportsAgainst) {
        return new PersonRow(u.getId(), u.getFullName(), u.getUniversityEmail(), u.getRole(),
                u.isSuspended(), u.averageRating(), u.getRatingCount(), u.getNoShowCount(),
                reportsAgainst.getOrDefault(u.getId(), 0L));
    }

    // ---------------- side menu counters ----------------

    @GetMapping("/badges")
    public Badges badges() {
        LocalDate today = LocalDate.now();
        List<DriverDocument> expiring = documents.findByStatusAndExpiryDateBetween(
                "APPROVED", today, today.plusDays(30));
        return new Badges(
                documents.findByStatusOrderByIdAsc("NEEDS_REVIEW").size(),
                expiring.size(),
                reports.countByStatus("OPEN"));
    }

    // ---------------- reports page ----------------

    @GetMapping("/reports/insights")
    public Insights insights(@RequestParam(defaultValue = "30") int days) {
        int period = Math.min(Math.max(days, 1), 365);
        LocalDate today = LocalDate.now();
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime from = today.minusDays(period - 1L).atStartOfDay();

        List<User> allUsers = users.findAll();
        List<Trip> allTrips = trips.findAll();
        List<Booking> allBookings = bookings.findAll();
        List<Rating> allRatings = ratings.findAll();
        List<Report> allReports = reports.findAll();

        Map<Long, Long> reportsAgainst = allReports.stream()
                .collect(Collectors.groupingBy(r -> r.getReported().getId(), Collectors.counting()));

        // trips whose departure is inside the period (upcoming ones are in too, they just are not finished)
        List<Trip> periodTrips = allTrips.stream()
                .filter(t -> !t.getDepartureTime().isBefore(from))
                .toList();
        long completed = periodTrips.stream().filter(t -> "COMPLETED".equals(t.getStatus())).count();
        long cancelled = periodTrips.stream().filter(t -> "CANCELLED".equals(t.getStatus())).count();
        long expired = periodTrips.stream().filter(t -> "EXPIRED".equals(t.getStatus())).count();
        long finished = completed + cancelled + expired;

        List<Booking> periodBookings = allBookings.stream()
                .filter(b -> b.getCreatedAt() != null && !b.getCreatedAt().isBefore(from))
                .toList();
        long noShows = allBookings.stream()
                .filter(b -> "NO_SHOW".equals(b.getAttendance()))
                .filter(b -> !b.getTrip().getDepartureTime().isBefore(from))
                .count();
        long accepted = allBookings.stream()
                .filter(b -> "CONFIRMED".equals(b.getStatus()))
                .filter(b -> !b.getTrip().getDepartureTime().isBefore(from)
                        && b.getTrip().getDepartureTime().isBefore(now))
                .count();

        List<Rating> periodRatings = allRatings.stream()
                .filter(r -> !r.getCreatedAt().isBefore(from))
                .toList();

        Kpis kpis = new Kpis(
                allUsers.stream().filter(u -> !"ADMIN".equals(u.getRole())
                        && u.getCreatedAt() != null && !u.getCreatedAt().isBefore(from)).count(),
                finished, completed, cancelled,
                pct(completed, finished), pct(cancelled, finished),
                periodTrips.stream().map(t -> t.getDriver().getId()).distinct().count(),
                periodBookings.size(), noShows, pct(noShows, accepted),
                periodRatings.size(),
                periodRatings.isEmpty() ? null
                        : Math.round(periodRatings.stream().mapToInt(Rating::getScore).average().orElse(0) * 10) / 10.0);

        // one bar per day, zero days included
        Map<String, Long> tripsPerDay = new TreeMap<>();
        Map<String, Long> signupsPerDay = new TreeMap<>();
        for (int i = 0; i < period; i++) {
            String d = today.minusDays(period - 1L - i).toString();
            tripsPerDay.put(d, 0L);
            signupsPerDay.put(d, 0L);
        }
        for (Trip t : periodTrips) {
            tripsPerDay.computeIfPresent(t.getDepartureTime().toLocalDate().toString(), (k, v) -> v + 1);
        }
        for (User u : allUsers) {
            if (u.getCreatedAt() != null && !"ADMIN".equals(u.getRole())) {
                signupsPerDay.computeIfPresent(u.getCreatedAt().toLocalDate().toString(), (k, v) -> v + 1);
            }
        }

        Map<String, Long> distribution = new TreeMap<>();
        for (int s = 1; s <= 5; s++) distribution.put(String.valueOf(s), 0L);
        for (Rating r : allRatings) {
            distribution.computeIfPresent(String.valueOf(r.getScore()), (k, v) -> v + 1);
        }

        List<PersonRow> lowRated = allUsers.stream()
                .filter(u -> u.getRatingCount() >= 3 && u.averageRating() != null && u.averageRating() < 3.5)
                .sorted(Comparator.comparing(User::averageRating))
                .limit(TOP)
                .map(u -> person(u, reportsAgainst))
                .toList();

        List<LowRatingRow> recentLow = allRatings.stream()
                .filter(r -> r.getScore() <= 2)
                .sorted(Comparator.comparing(Rating::getId).reversed())
                .limit(20)
                .map(r -> new LowRatingRow(r.getId(), r.getScore(), r.getComment(),
                        r.getRater().getFullName(), r.getRater().getId(),
                        r.getRatee().getFullName(), r.getRatee().getId(),
                        r.getTrip() == null ? null : r.getTrip().getFromLocation() + " to " + r.getTrip().getToLocation(),
                        r.getCreatedAt().toString()))
                .toList();

        List<PersonRow> noShowUsers = allUsers.stream()
                .filter(u -> u.getNoShowCount() > 0)
                .sorted(Comparator.comparingInt(User::getNoShowCount).reversed())
                .limit(TOP)
                .map(u -> person(u, reportsAgainst))
                .toList();

        List<NoShowRow> recentNoShows = allBookings.stream()
                .filter(b -> "NO_SHOW".equals(b.getAttendance()))
                .sorted(Comparator.comparing(Booking::getId).reversed())
                .limit(20)
                .map(b -> new NoShowRow(b.getId(), b.getPassenger().getFullName(), b.getPassenger().getId(),
                        b.getTrip().getDriver().getFullName(), b.getTrip().getDriver().getId(),
                        b.getTrip().getFromLocation() + " to " + b.getTrip().getToLocation(),
                        b.getTrip().getDepartureTime().toString()))
                .toList();

        Map<Long, List<Trip>> byDriver = periodTrips.stream()
                .collect(Collectors.groupingBy(t -> t.getDriver().getId()));
        List<CancelRow> cancellers = byDriver.entrySet().stream()
                .map(e -> {
                    long c = e.getValue().stream().filter(t -> "CANCELLED".equals(t.getStatus())).count();
                    return new CancelRow(e.getKey(), e.getValue().get(0).getDriver().getFullName(),
                            c, e.getValue().size(), pct(c, e.getValue().size()));
                })
                .filter(r -> r.cancelled() > 0)
                .sorted(Comparator.comparingLong(CancelRow::cancelled).reversed()
                        .thenComparing(r -> r.rate() == null ? 0.0 : -r.rate()))
                .limit(TOP)
                .toList();

        List<ExpiringRow> expiring = documents.findByStatusAndExpiryDateBetween("APPROVED", today, today.plusDays(30))
                .stream()
                .sorted(Comparator.comparing(DriverDocument::getExpiryDate))
                .map(d -> new ExpiringRow(d.getId(), d.getType(), d.getUser().getFullName(), d.getUser().getId(),
                        d.getPlateNumber() != null ? d.getPlateNumber() : d.getDocumentNumber(),
                        d.getExpiryDate().toString(), ChronoUnit.DAYS.between(today, d.getExpiryDate())))
                .toList();

        List<Report> periodReports = allReports.stream()
                .filter(r -> !r.getCreatedAt().isBefore(from))
                .toList();
        Map<String, Long> byCategory = periodReports.stream()
                .collect(Collectors.groupingBy(Report::getCategory, TreeMap::new, Collectors.counting()));
        List<PersonRow> mostReported = reportsAgainst.entrySet().stream()
                .filter(e -> e.getValue() >= 2)
                .sorted(Map.Entry.<Long, Long>comparingByValue().reversed())
                .limit(TOP)
                .map(e -> allUsers.stream().filter(u -> Objects.equals(u.getId(), e.getKey())).findFirst().orElse(null))
                .filter(Objects::nonNull)
                .map(u -> person(u, reportsAgainst))
                .toList();

        return new Insights(period, from.toLocalDate().toString(), kpis, tripsPerDay, signupsPerDay,
                distribution, lowRated, recentLow, noShowUsers, recentNoShows, cancellers, expiring,
                new IncidentStats(allReports.stream().filter(r -> "OPEN".equals(r.getStatus())).count(),
                        periodReports.size(), byCategory, mostReported));
    }
}