package com.bns.bnsride.controller;

import com.bns.bnsride.maps.ApiProblem;
import com.bns.bnsride.maps.MapsSettings;
import com.bns.bnsride.maps.MapsViews;
import com.bns.bnsride.maps.RequestRateLimiter;
import com.bns.bnsride.maps.routing.GeoPoint;
import com.bns.bnsride.maps.routing.RouteResult;
import com.bns.bnsride.maps.routing.RoutingService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;

/**
 * Google Maps helpers for the app (added). The Routes API key stays on this server: the app asks
 * for a route here instead of calling Google with a server key itself.
 */
@RestController
@RequestMapping("/api/maps")
public class MapsController {

    private final RoutingService routing;
    private final MapsSettings settings;
    private final RequestRateLimiter limiter;

    public MapsController(RoutingService routing, MapsSettings settings, RequestRateLimiter limiter) {
        this.routing = routing;
        this.settings = settings;
        this.limiter = limiter;
    }

    @ExceptionHandler(ApiProblem.class)
    public ResponseEntity<Map<String, Object>> problem(ApiProblem e) {
        return e.toResponse();
    }

    @GetMapping("/status")
    public MapsViews.StatusView status() {
        RoutingService.Status s = routing.status();
        return new MapsViews.StatusView(s.routesApiConfigured(), s.usingGoogle(),
                s.lastSuccessAt() == null ? null : s.lastSuccessAt().toString(),
                s.lastFailureAt() == null ? null : s.lastFailureAt().toString(),
                s.lastError(), settings.driverUpdateIntervalSeconds(), settings.passengerPollSeconds(),
                settings.instantMaxLeadMinutes());
    }

    public record RouteRequest(Double originLatitude, Double originLongitude,
                               Double destinationLatitude, Double destinationLongitude,
                               String departureTime) {
    }

    /** Road distance, duration and polyline between two points (Compute Routes). */
    @PostMapping("/route")
    public MapsViews.RouteView route(@RequestBody RouteRequest req, Authentication authentication) {
        limiter.check("route", authentication.getName(), settings.routeRequestsPerMinute());
        GeoPoint origin = req == null ? null : GeoPoint.ofNullable(req.originLatitude(), req.originLongitude());
        GeoPoint destination = req == null ? null : GeoPoint.ofNullable(req.destinationLatitude(), req.destinationLongitude());
        if (origin == null || destination == null) {
            throw new ApiProblem(HttpStatus.BAD_REQUEST, "Both points are required and must be valid coordinates");
        }
        LocalDateTime departure = null;
        if (req.departureTime() != null && !req.departureTime().isBlank()) {
            try {
                departure = LocalDateTime.parse(req.departureTime().trim());
            } catch (DateTimeParseException e) {
                throw new ApiProblem(HttpStatus.BAD_REQUEST, "departureTime must look like 2026-10-20T08:00");
            }
        }
        RouteResult r = routing.route(origin, destination, List.of(), departure);
        return new MapsViews.RouteView(MapsViews.PlaceView.of(origin, null), MapsViews.PlaceView.of(destination, null),
                r.encodedPolyline(), r.distanceMeters(), r.durationSeconds(), r.estimated());
    }
}
