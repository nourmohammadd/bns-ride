package com.bns.bnsride.controller;

import com.bns.bnsride.dto.BookingLocationRequest;
import com.bns.bnsride.maps.ApiProblem;
import com.bns.bnsride.maps.DriverCardService;
import com.bns.bnsride.maps.InstantBookingService;
import com.bns.bnsride.maps.MapsSettings;
import com.bns.bnsride.maps.MapsViews;
import com.bns.bnsride.maps.RequestRateLimiter;
import com.bns.bnsride.maps.RideMatchingService;
import com.bns.bnsride.maps.TripGeoService;
import com.bns.bnsride.maps.routing.GeoPoint;
import com.bns.bnsride.model.Trip;
import com.bns.bnsride.model.User;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Location-aware search for passengers (added). Scheduled and instant rides stay separate:
 * the scheduled search never returns instant rides, the instant search only returns them, and an
 * instant ride can only be requested through /api/rides/instant/{id}/request.
 */
@RestController
@RequestMapping("/api/rides")
public class RideSearchController {

    private final UserRepository users;
    private final TripRepository trips;
    private final RideMatchingService matching;
    private final TripGeoService tripGeo;
    private final InstantBookingService instantBooking;
    private final RequestRateLimiter limiter;
    private final MapsSettings settings;
    private final DriverCardService driverCards;

    public RideSearchController(UserRepository users, TripRepository trips, RideMatchingService matching,
                                TripGeoService tripGeo, InstantBookingService instantBooking,
                                RequestRateLimiter limiter, MapsSettings settings, DriverCardService driverCards) {
        this.users = users;
        this.trips = trips;
        this.matching = matching;
        this.tripGeo = tripGeo;
        this.instantBooking = instantBooking;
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

    private static GeoPoint point(Double lat, Double lng, String what, boolean required) {
        GeoPoint p = GeoPoint.ofNullable(lat, lng);
        if (p == null && (required || lat != null || lng != null)) {
            throw new ApiProblem(HttpStatus.BAD_REQUEST, "Choose a valid " + what + " on the map");
        }
        return p;
    }

    /**
     * Scheduled rides ranked for a passenger's point. TO_UNIVERSITY: lat/lng is the pickup.
     * FROM_UNIVERSITY: the passenger boards on campus and lat/lng is the drop-off.
     */
    @GetMapping("/scheduled/search")
    public MapsViews.SearchView scheduled(@RequestParam String direction,
                                          @RequestParam Double lat,
                                          @RequestParam Double lng,
                                          @RequestParam(required = false) Long universityId,
                                          @RequestParam(required = false) String date,
                                          @RequestParam(required = false) String time,
                                          Authentication authentication) {
        User me = me(authentication);
        limiter.check("search", authentication.getName(), settings.searchRequestsPerMinute());
        GeoPoint p = point(lat, lng, "location", true);
        LocalDate day = null;
        if (date != null && !date.isBlank()) {
            try {
                day = LocalDate.parse(date.trim());
            } catch (DateTimeParseException e) {
                throw new ApiProblem(HttpStatus.BAD_REQUEST, "date must look like 2026-10-25");
            }
        }
        LocalTime preferred = null;
        if (time != null && !time.isBlank()) {
            try {
                preferred = LocalTime.parse(time.trim());
            } catch (DateTimeParseException e) {
                throw new ApiProblem(HttpStatus.BAD_REQUEST, "time must look like 08:30");
            }
        }
        return driverCards.decorate(matching.searchScheduled(me, universityId, direction, day, p, preferred), false);
    }

    /** Instant rides near the passenger right now. FROM_UNIVERSITY rides also need destLat/destLng. */
    @GetMapping("/instant/search")
    public MapsViews.SearchView instant(@RequestParam String direction,
                                        @RequestParam Double lat,
                                        @RequestParam Double lng,
                                        @RequestParam(required = false) Double destLat,
                                        @RequestParam(required = false) Double destLng,
                                        @RequestParam(required = false) Long universityId,
                                        Authentication authentication) {
        User me = me(authentication);
        limiter.check("search", authentication.getName(), settings.searchRequestsPerMinute());
        GeoPoint pickup = point(lat, lng, "pickup location", true);
        GeoPoint dropoff = point(destLat, destLng, "destination", false);
        // vehicle, verified badge and rounded driver positions for the "drivers nearby" map
        return driverCards.decorate(matching.searchInstant(me, universityId, direction, pickup, dropoff), true);
    }

    /** Requests a seat on an instant ride, after re-checking that it still fits. */
    @PostMapping("/instant/{tripId}/request")
    public ResponseEntity<?> requestInstant(@PathVariable Long tripId,
                                            @RequestBody BookingLocationRequest body,
                                            Authentication authentication) {
        User me = me(authentication);
        limiter.check("search", authentication.getName(), settings.searchRequestsPerMinute());
        TripGeoService.BookingLocation where;
        try {
            where = tripGeo.parse(body);
        } catch (IllegalArgumentException e) {
            throw new ApiProblem(HttpStatus.BAD_REQUEST, e.getMessage());
        }
        if (where == null || where.pickup() == null) {
            throw new ApiProblem(HttpStatus.BAD_REQUEST, "Choose your pickup location on the map");
        }
        Trip trip = trips.findById(tripId)
                .orElseThrow(() -> new ApiProblem(HttpStatus.NOT_FOUND, "Trip not found"));
        if (!trip.isInstant()) {
            throw new ApiProblem(HttpStatus.BAD_REQUEST, "This is a scheduled ride. Request it from Find a trip");
        }

        MapsViews.MatchInfoView fit = matching.evaluateInstant(me, trip, where.pickup(), where.dropoff());
        if (!fit.suitable()) {
            Map<String, Object> err = new LinkedHashMap<>();
            err.put("error", fit.reasons().isEmpty() ? "This ride does not fit your trip" : fit.reasons().get(0));
            err.put("code", "NOT_SUITABLE");
            err.put("reasons", fit.reasons());
            return ResponseEntity.status(HttpStatus.CONFLICT).body(err);
        }

        String meeting = tripGeo.meetingText(trip, where);
        if (fit.driverToPickupSeconds() != null && fit.driverToPickupSeconds() > 0) {
            long min = Math.max(1, Math.round(fit.driverToPickupSeconds() / 60.0));
            meeting = (meeting == null ? "" : meeting + " · ") + "driver about " + min + " min away";
            if (meeting.length() > 250) meeting = meeting.substring(0, 250);
        }
        return instantBooking.request(tripId, me, where, meeting);
    }
}
