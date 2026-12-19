package com.bns.bnsride.maps.tracking;

import com.bns.bnsride.maps.ApiProblem;
import com.bns.bnsride.maps.MapsSettings;
import com.bns.bnsride.maps.MapsViews.DriverPositionView;
import com.bns.bnsride.maps.MapsViews.LocationAck;
import com.bns.bnsride.maps.MapsViews.PlaceView;
import com.bns.bnsride.maps.MapsViews.StopView;
import com.bns.bnsride.maps.MapsViews.TrackingView;
import com.bns.bnsride.maps.RideMatchingService;
import com.bns.bnsride.maps.RideMatchingService.RemainingRoute;
import com.bns.bnsride.maps.RideMatchingService.RemainingStop;
import com.bns.bnsride.maps.matching.RouteStop;
import com.bns.bnsride.maps.routing.GeoMath;
import com.bns.bnsride.maps.routing.GeoPoint;
import com.bns.bnsride.model.Booking;
import com.bns.bnsride.model.Trip;
import com.bns.bnsride.model.TripLiveLocation;
import com.bns.bnsride.model.User;
import com.bns.bnsride.repository.BookingRepository;
import com.bns.bnsride.repository.TripLiveLocationRepository;
import com.bns.bnsride.repository.TripRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Live driver location.
 *
 * <p>Transport: plain REST polling, the same pattern the existing chat uses (GET .../chat?after=).
 * The driver app POSTs its GPS position every app.tracking.driver-update-interval-seconds; an
 * accepted passenger's app GETs the tracking view every few seconds. No WebSocket server or Firebase
 * Realtime Database is added: polling fits the existing stateless JWT REST API and works through
 * ngrok unchanged. FCM is still used only for notifications, not for streaming positions.
 *
 * <p>ETAs come from Google Compute Routes along the optimized order of the remaining stops, are
 * cached per trip and refreshed only when they are older than app.tracking.eta-refresh-seconds and
 * the driver moved app.tracking.eta-refresh-distance-meters (or after three refresh periods), so many
 * passengers polling one trip do not multiply API calls.
 */
@Service
public class LiveTrackingService {

    private static final Logger log = LoggerFactory.getLogger(LiveTrackingService.class);

    private final MapsSettings settings;
    private final TripRepository trips;
    private final BookingRepository bookings;
    private final TripLiveLocationRepository locations;
    private final RideMatchingService matching;

    private final Map<Long, EtaSnapshot> etaCache = new ConcurrentHashMap<>();
    private final Map<Long, Object> etaLocks = new ConcurrentHashMap<>();

    public LiveTrackingService(MapsSettings settings, TripRepository trips, BookingRepository bookings,
                               TripLiveLocationRepository locations, RideMatchingService matching) {
        this.settings = settings;
        this.trips = trips;
        this.bookings = bookings;
        this.locations = locations;
        this.matching = matching;
    }

    /** Body of POST /api/trips/{id}/location. */
    public record LocationUpdate(Double latitude, Double longitude, Double accuracy, Double heading, Double speed) {
    }

    private record EtaSnapshot(LocalDateTime computedAt, GeoPoint from, String signature, RemainingRoute route) {
    }

    // =========================================================== driver side

    @Transactional
    public LocationAck update(Long tripId, User driver, LocationUpdate u) {
        Trip trip = trips.findById(tripId)
                .orElseThrow(() -> new ApiProblem(HttpStatus.NOT_FOUND, "Trip not found"));
        if (!trip.getDriver().getId().equals(driver.getId())) {
            throw new ApiProblem(HttpStatus.FORBIDDEN, "Only the driver of this trip can share its location");
        }
        if (!TrackingPolicy.driverMayShare(trip)) {
            throw new ApiProblem(HttpStatus.CONFLICT, TrackingPolicy.endedMessage(trip), "TRACKING_NOT_ACTIVE");
        }
        GeoPoint p = u == null ? null : GeoPoint.ofNullable(u.latitude(), u.longitude());
        if (p == null) {
            throw new ApiProblem(HttpStatus.BAD_REQUEST, "latitude and longitude are required and must be valid");
        }

        LocalDateTime now = LocalDateTime.now();
        TripLiveLocation loc = locations.findById(tripId).orElse(null);
        boolean recent = loc != null && loc.hasPosition() && loc.getUpdatedAt() != null;
        if (recent && loc.getUpdatedAt().isAfter(now.minusSeconds(settings.minUpdateGapSeconds()))) {
            return ack(false, "TOO_FREQUENT", true);
        }
        Double accuracy = positive(u.accuracy());
        if (accuracy != null && accuracy > settings.maxAccuracyMeters()
                && recent && loc.getUpdatedAt().isAfter(now.minusSeconds(settings.staleAfterSeconds()))) {
            // keep the last good fix instead of jumping to an inaccurate one
            return ack(false, "LOW_ACCURACY", true);
        }

        if (loc == null) {
            loc = new TripLiveLocation();
            loc.setTrip(trip);
            loc.setDriver(driver);
        }
        loc.setLatitude(p.latitude());
        loc.setLongitude(p.longitude());
        loc.setAccuracyMeters(accuracy);
        loc.setHeadingDegrees(u.heading() != null && Double.isFinite(u.heading()) && u.heading() >= 0 && u.heading() < 360.0001
                ? u.heading() : null);
        loc.setSpeedMetersPerSecond(positive(u.speed()));
        loc.setSharing(true);
        loc.setUpdatedAt(now);
        locations.save(loc);
        return ack(true, null, true);
    }

    @Transactional
    public LocationAck stopSharing(Long tripId, User driver) {
        Trip trip = trips.findById(tripId)
                .orElseThrow(() -> new ApiProblem(HttpStatus.NOT_FOUND, "Trip not found"));
        if (!trip.getDriver().getId().equals(driver.getId())) {
            throw new ApiProblem(HttpStatus.FORBIDDEN, "Only the driver of this trip can change its location sharing");
        }
        locations.findById(tripId).ifPresent(loc -> {
            loc.setLatitude(null);
            loc.setLongitude(null);
            loc.setAccuracyMeters(null);
            loc.setHeadingDegrees(null);
            loc.setSpeedMetersPerSecond(null);
            loc.setSharing(false);
            loc.setUpdatedAt(LocalDateTime.now());
            locations.save(loc);
        });
        etaCache.remove(tripId);
        return ack(false, "STOPPED", false);
    }

    /** First position of a new instant ride, stored with the trip so passengers can find it right away. */
    @Transactional
    public void recordInitial(Trip trip, User driver, GeoPoint p, Double accuracy) {
        TripLiveLocation loc = locations.findById(trip.getId()).orElseGet(TripLiveLocation::new);
        if (loc.getTrip() == null) {
            loc.setTrip(trip);
            loc.setDriver(driver);
        }
        loc.setLatitude(p.latitude());
        loc.setLongitude(p.longitude());
        loc.setAccuracyMeters(positive(accuracy));
        loc.setSharing(true);
        loc.setUpdatedAt(LocalDateTime.now());
        locations.save(loc);
    }

    private LocationAck ack(boolean accepted, String reason, boolean sharing) {
        return new LocationAck(accepted, reason, sharing, settings.driverUpdateIntervalSeconds());
    }

    // =========================================================== viewer side

    @Transactional(readOnly = true)
    public TrackingView view(Long tripId, User viewer) {
        Trip trip = trips.findById(tripId)
                .orElseThrow(() -> new ApiProblem(HttpStatus.NOT_FOUND, "Trip not found"));
        boolean isDriver = trip.getDriver().getId().equals(viewer.getId());
        Booking mine = null;
        if (!isDriver) {
            mine = bookings.findFirstByTripIdAndPassengerId(tripId, viewer.getId())
                    .orElseThrow(() -> new ApiProblem(HttpStatus.FORBIDDEN, "You are not on this trip"));
        }
        PlaceView origin = PlaceView.of(RideMatchingService.origin(trip), trip.getFromLocation());
        PlaceView destination = PlaceView.of(RideMatchingService.destination(trip), trip.getToLocation());

        if (!TrackingPolicy.driverMayShare(trip)) {
            return inactive(trip, TrackingPolicy.endedMessage(trip), origin, destination, mine);
        }
        if (!isDriver && !TrackingPolicy.passengerMayView(trip, mine)) {
            throw new ApiProblem(HttpStatus.FORBIDDEN,
                    "Live tracking is only for accepted passengers of this trip", "TRACKING_NOT_ALLOWED");
        }

        PlaceView myPickup = mine == null ? null : PlaceView.of(
                GeoPoint.ofNullable(mine.getPickupLatitude(), mine.getPickupLongitude()), mine.getPickupLabel());
        PlaceView myDropoff = mine == null ? null : PlaceView.of(
                GeoPoint.ofNullable(mine.getDropoffLatitude(), mine.getDropoffLongitude()), mine.getDropoffLabel());
        boolean pickedUp = mine != null && "PICKED_UP".equals(mine.getAttendance());

        TripLiveLocation loc = locations.findById(tripId).orElse(null);
        if (loc == null || !loc.hasPosition()) {
            String msg = loc != null && !loc.isSharing()
                    ? "The driver paused location sharing"
                    : "Waiting for the driver's location";
            return new TrackingView(trip.getId(), trip.getStatus(), trip.rideTypeOrDefault(), true, false, msg, null,
                    origin, destination, myPickup, myDropoff, pickedUp, null, null, null, null, null, null,
                    null, null, null, false, settings.passengerPollSeconds());
        }

        LocalDateTime now = LocalDateTime.now();
        long age = loc.getUpdatedAt() == null ? Long.MAX_VALUE : Math.max(0, Duration.between(loc.getUpdatedAt(), now).getSeconds());
        boolean stale = age > settings.staleAfterSeconds();
        DriverPositionView driver = new DriverPositionView(loc.getLatitude(), loc.getLongitude(), loc.getHeadingDegrees(),
                loc.getSpeedMetersPerSecond(), loc.getAccuracyMeters(),
                loc.getUpdatedAt() == null ? null : loc.getUpdatedAt().withNano(0).toString(), age, stale);

        RemainingRoute route = null;
        try {
            route = eta(trip, loc, now);
        } catch (RuntimeException e) {
            log.warn("ETA for trip {} could not be computed: {}", tripId, e.getMessage());
        }
        String message = stale ? "Last update " + (age / 60 > 0 ? (age / 60) + " min" : age + " s") + " ago" : null;
        if (route == null) {
            return new TrackingView(trip.getId(), trip.getStatus(), trip.rideTypeOrDefault(), true, true,
                    message == null ? "Route details are not available for this trip" : message, driver,
                    origin, destination, myPickup, myDropoff, pickedUp, null, null, null, null, null, null,
                    null, null, null, false, settings.passengerPollSeconds());
        }

        Long etaPickup = null;
        String etaPickupAt = null;
        Long pickupMeters = null;
        Integer before = null;
        Long etaDestination = seconds(now, route.arrivalAtDestination());
        String etaDestinationAt = text(route.arrivalAtDestination());
        List<StopView> stops = new ArrayList<>();
        String nextStop = route.stops().isEmpty() ? "Destination: " + trip.getToLocation() : null;

        for (int i = 0; i < route.stops().size(); i++) {
            RemainingStop s = route.stops().get(i);
            boolean isMine = mine != null && s.booking().getId().equals(mine.getId());
            if (i == 0) {
                nextStop = isDriver
                        ? s.booking().getPassenger().getFullName() + (s.kind() == RouteStop.Kind.PICKUP ? " (pickup)" : " (drop-off)")
                        : isMine ? (s.kind() == RouteStop.Kind.PICKUP ? "Your pickup" : "Your drop-off")
                        : "Another passenger's stop";
            }
            if (isMine && s.kind() == RouteStop.Kind.PICKUP) {
                etaPickup = seconds(now, s.eta());
                etaPickupAt = text(s.eta());
                pickupMeters = s.metersFromStart();
                before = i;
            }
            if (isMine && s.kind() == RouteStop.Kind.DROPOFF) {
                etaDestination = seconds(now, s.eta());
                etaDestinationAt = text(s.eta());
            }
            if (isDriver) {
                String label = s.booking().getPassenger().getFullName()
                        + (s.kind() == RouteStop.Kind.PICKUP ? " (pickup)" : " (drop-off)");
                stops.add(new StopView(i + 1, s.stopId(), s.booking().getId(), s.kind().name(), label,
                        PlaceView.of(s.point(), label), text(s.eta()), seconds(now, s.eta())));
            }
        }

        return new TrackingView(trip.getId(), trip.getStatus(), trip.rideTypeOrDefault(), true, true, message, driver,
                origin, destination, myPickup, myDropoff, pickedUp, route.polyline(),
                etaPickup, etaPickupAt, pickupMeters, etaDestination, etaDestinationAt,
                before, nextStop, isDriver ? stops : null, route.estimated(), settings.passengerPollSeconds());
    }

    private TrackingView inactive(Trip trip, String message, PlaceView origin, PlaceView destination, Booking mine) {
        return new TrackingView(trip.getId(), trip.getStatus(), trip.rideTypeOrDefault(), false, false, message, null,
                origin, destination, null, null, mine != null && "PICKED_UP".equals(mine.getAttendance()),
                null, null, null, null, null, null, null, null, null, false, settings.passengerPollSeconds());
    }

    /** Cached remaining route + ETAs for a trip, refreshed by time and distance moved. */
    private RemainingRoute eta(Trip trip, TripLiveLocation loc, LocalDateTime now) {
        GeoPoint from = GeoPoint.ofNullable(loc.getLatitude(), loc.getLongitude());
        if (from == null) return null;
        String signature = signature(trip);
        Object lock = etaLocks.computeIfAbsent(trip.getId(), k -> new Object());
        synchronized (lock) {
            EtaSnapshot snap = etaCache.get(trip.getId());
            if (snap != null && snap.signature().equals(signature) && snap.route() != null) {
                long age = Duration.between(snap.computedAt(), now).getSeconds();
                double moved = GeoMath.haversineMeters(snap.from(), from);
                boolean young = age < settings.etaRefreshSeconds();
                boolean barelyMoved = moved < settings.etaRefreshDistanceMeters() && age < 3L * settings.etaRefreshSeconds();
                if (young || barelyMoved) return snap.route();
            }
            RideMatchingService.Start start = matching.start(trip, now);
            RideMatchingService.Start live = new RideMatchingService.Start(from, true, start.time());
            List<String> previous = snap == null || snap.route() == null ? null : snap.route().order();
            RemainingRoute route = matching.remainingRoute(trip, live, previous);
            etaCache.put(trip.getId(), new EtaSnapshot(now, from, signature, route));
            return route;
        }
    }

    /** Changes whenever a passenger is accepted, cancelled, picked up or marked as a no-show. */
    private String signature(Trip trip) {
        StringBuilder sb = new StringBuilder();
        for (Booking b : bookings.findByTripIdAndStatus(trip.getId(), "CONFIRMED")) {
            sb.append(b.getId()).append(':').append(b.getAttendance()).append(';');
        }
        return sb.toString();
    }

    // =========================================================== cleanup

    /**
     * Deletes positions of trips that are no longer trackable (completed, cancelled, expired) and
     * clears positions that stopped updating, so no location outlives its trip.
     */
    @Scheduled(fixedDelayString = "${app.tracking.cleanup-interval-ms:30000}",
            initialDelayString = "${app.tracking.cleanup-interval-ms:30000}")
    @Transactional
    public void cleanup() {
        LocalDateTime cutoff = LocalDateTime.now().minusMinutes(settings.locationMaxAgeMinutes());
        for (TripLiveLocation loc : locations.findAll()) {
            Trip t = loc.getTrip();
            if (!TrackingPolicy.driverMayShare(t)) {
                locations.delete(loc);
                etaCache.remove(t.getId());
                etaLocks.remove(t.getId());
            } else if (loc.hasPosition() && loc.getUpdatedAt() != null && loc.getUpdatedAt().isBefore(cutoff)) {
                loc.setLatitude(null);
                loc.setLongitude(null);
                loc.setSharing(false);
                locations.save(loc);
                etaCache.remove(t.getId());
            }
        }
        etaCache.keySet().removeIf(id -> !locations.existsById(id));
    }

    // =========================================================== helpers

    private static Double positive(Double v) {
        return v != null && Double.isFinite(v) && v >= 0 ? v : null;
    }

    private static Long seconds(LocalDateTime now, LocalDateTime at) {
        return at == null ? null : Math.max(0, Duration.between(now, at).getSeconds());
    }

    private static String text(LocalDateTime t) {
        return t == null ? null : t.withNano(0).toString();
    }
}
