package com.bns.bnsride.controller;

import com.bns.bnsride.maps.ApiProblem;
import com.bns.bnsride.maps.DriverCardService;
import com.bns.bnsride.maps.MapsSettings;
import com.bns.bnsride.maps.MapsViews;
import com.bns.bnsride.maps.RequestRateLimiter;
import com.bns.bnsride.maps.RideMatchingService;
import com.bns.bnsride.maps.tracking.LiveTrackingService;
import com.bns.bnsride.model.Booking;
import com.bns.bnsride.model.Trip;
import com.bns.bnsride.model.User;
import com.bns.bnsride.repository.BookingRepository;
import com.bns.bnsride.repository.TripRepository;
import com.bns.bnsride.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Per-trip Google Maps endpoints (added): smart matching and pickup order for the driver,
 * live location for the driver, live tracking for accepted passengers.
 */
@RestController
public class TripMapsController {

    private final UserRepository users;
    private final TripRepository trips;
    private final BookingRepository bookings;
    private final RideMatchingService matching;
    private final LiveTrackingService tracking;
    private final RequestRateLimiter limiter;
    private final MapsSettings settings;
    private final DriverCardService driverCards;

    public TripMapsController(UserRepository users, TripRepository trips, BookingRepository bookings,
                              RideMatchingService matching, LiveTrackingService tracking,
                              RequestRateLimiter limiter, MapsSettings settings, DriverCardService driverCards) {
        this.users = users;
        this.trips = trips;
        this.bookings = bookings;
        this.matching = matching;
        this.tracking = tracking;
        this.limiter = limiter;
        this.settings = settings;
        this.driverCards = driverCards;
    }

    @ExceptionHandler(ApiProblem.class)
    public ResponseEntity<Map<String, Object>> problem(ApiProblem e) {
        return e.toResponse();
    }

    private User me(Authentication authentication) {
        return users.findByUniversityEmail(authentication.getName())
                .orElseThrow(() -> new ApiProblem(HttpStatus.UNAUTHORIZED, "User not found"));
    }

    private Trip trip(Long id) {
        return trips.findById(id).orElseThrow(() -> new ApiProblem(HttpStatus.NOT_FOUND, "Trip not found"));
    }

    private static boolean isDriver(Trip t, User u) {
        return t.getDriver().getId().equals(u.getId());
    }

    /** Greedy Ride Matching over the trip's pending requests. Driver only. Suggests; never accepts by itself. */
    @GetMapping("/api/trips/{id}/matching")
    public MapsViews.MatchingView matching(@PathVariable Long id, Authentication authentication) {
        User me = me(authentication);
        Trip t = trip(id);
        if (!isDriver(t, me)) throw new ApiProblem(HttpStatus.FORBIDDEN, "This is not your trip");
        limiter.check("matching", authentication.getName(), settings.searchRequestsPerMinute());
        return matching.matchTrip(t);
    }

    /**
     * Optimized pickup order and road route of the accepted passengers. The driver sees every stop;
     * an accepted passenger sees the route but only their own stop.
     */
    @GetMapping("/api/trips/{id}/route")
    public MapsViews.TripRouteView route(@PathVariable Long id, Authentication authentication) {
        User me = me(authentication);
        Trip t = trip(id);
        Booking mine = null;
        if (!isDriver(t, me)) {
            mine = bookings.findFirstByTripIdAndPassengerId(id, me.getId())
                    .filter(b -> "CONFIRMED".equals(b.getStatus()))
                    .orElseThrow(() -> new ApiProblem(HttpStatus.FORBIDDEN,
                            "The route is shown to the driver and accepted passengers only"));
        }
        limiter.check("route", authentication.getName(), settings.routeRequestsPerMinute());
        return matching.tripRoute(t, mine);
    }

    /** The driver's app sends its GPS position here while the trip is trackable. */
    @PostMapping("/api/trips/{id}/location")
    public MapsViews.LocationAck updateLocation(@PathVariable Long id,
                                                @RequestBody LiveTrackingService.LocationUpdate body,
                                                Authentication authentication) {
        User me = me(authentication);
        limiter.check("location", authentication.getName(), 120);
        return tracking.update(id, me, body);
    }

    /** The driver pauses sharing. The last position is erased at once. */
    @PostMapping("/api/trips/{id}/location/stop")
    public MapsViews.LocationAck stopLocation(@PathVariable Long id, Authentication authentication) {
        return tracking.stopSharing(id, me(authentication));
    }

    /** Live driver position, route and ETAs for the driver or an accepted passenger of the trip. */
    @GetMapping("/api/trips/{id}/tracking")
    public MapsViews.TrackingView tracking(@PathVariable Long id, Authentication authentication) {
        User me = me(authentication);
        limiter.check("tracking", authentication.getName(), 120);
        MapsViews.TrackingView view = tracking.view(id, me);
        // active views are only returned to the driver or an accepted passenger (see LiveTrackingService),
        // so the plate number is safe to add here: the passenger needs it to find the car at pickup
        if (view.active()) {
            view = view.withVehicle(driverCards.vehicle(trip(id).getDriver().getId(), true));
        }
        return view;
    }
}
