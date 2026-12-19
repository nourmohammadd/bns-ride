package com.bns.bnsride.maps.routing;

import com.bns.bnsride.maps.MapsSettings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Road distances, durations and route geometry for the rest of the app.
 *
 * Uses the Google Routes API (Compute Routes / Compute Route Matrix) when app.maps.routes-api-key is
 * set. Results are cached briefly (app.maps.cache-seconds) because Route Matrix is billed per element.
 * If the key is missing or Google fails, it falls back to straight-line estimates and marks every
 * result estimated=true; after a failure Google is skipped for app.maps.failure-cooldown-seconds so
 * a broken key does not slow every request down.
 */
@Service
public class RoutingService {

    private static final Logger log = LoggerFactory.getLogger(RoutingService.class);
    private static final int MAX_CACHE_ENTRIES = 2000;

    private final MapsSettings settings;
    private final GoogleRoutesClient google;
    private final EstimatedRouting fallback;

    private final Map<String, Cached<RouteMatrix>> matrixCache = new ConcurrentHashMap<>();
    private final Map<String, Cached<RouteResult>> routeCache = new ConcurrentHashMap<>();

    private volatile Instant lastFailureAt;
    private volatile String lastError;
    private volatile Instant lastSuccessAt;

    public RoutingService(MapsSettings settings) {
        this.settings = settings;
        this.google = settings.routesApiConfigured()
                ? new GoogleRoutesClient(settings.routesApiKey(), settings.routesBaseUrl(), settings.timeoutSeconds())
                : null;
        this.fallback = new EstimatedRouting(settings.fallbackRoadFactor(), settings.fallbackSpeedKmh());
        if (google == null) {
            log.warn("app.maps.routes-api-key is not set: road distances and ETAs will be ESTIMATES "
                    + "(set the GOOGLE_ROUTES_API_KEY environment variable to use the Google Routes API)");
        }
    }

    private record Cached<T>(T value, Instant at) {
    }

    public record Status(boolean routesApiConfigured, boolean usingGoogle, Instant lastSuccessAt,
                         Instant lastFailureAt, String lastError) {
    }

    public Status status() {
        return new Status(google != null, google != null && !coolingDown(), lastSuccessAt, lastFailureAt, lastError);
    }

    public boolean googleConfigured() {
        return google != null;
    }

    // ------------------------------------------------------------------ routes

    /** Road route origin -> via... -> destination (Google Compute Routes). */
    public RouteResult route(GeoPoint origin, GeoPoint destination, List<GeoPoint> via, LocalDateTime departure) {
        List<GeoPoint> intermediates = via == null ? List.of() : via;
        Instant when = futureInstant(departure);
        String key = settings.routingPreference() + "|" + bucket(when) + "|" + origin.key() + ">"
                + keys(intermediates) + ">" + destination.key();
        RouteResult hit = fromCache(routeCache, key);
        if (hit != null) return hit;

        if (useGoogle()) {
            try {
                RouteResult r = google.computeRoute(origin, destination, intermediates, settings.routingPreference(), when);
                succeeded();
                put(routeCache, key, r);
                return r;
            } catch (RuntimeException e) {
                failed("computeRoutes", e);
            }
        }
        return fallback.route(origin, destination, intermediates);
    }

    // ------------------------------------------------------------------ matrix

    /**
     * Road durations/distances from every point in originIndexes to every point in destinationIndexes
     * (indexes into points). Pairs that were not requested stay unknown in the returned matrix.
     */
    public RouteMatrix matrix(List<GeoPoint> points, List<Integer> originIndexes, List<Integer> destinationIndexes,
                              LocalDateTime departure) {
        List<Integer> origins = new ArrayList<>(new LinkedHashSet<>(originIndexes));
        List<Integer> destinations = new ArrayList<>(new LinkedHashSet<>(destinationIndexes));
        Instant when = futureInstant(departure);
        String key = settings.matrixRoutingPreference() + "|" + bucket(when) + "|" + keys(points)
                + "|" + origins + "|" + destinations;
        RouteMatrix hit = fromCache(matrixCache, key);
        if (hit != null) return hit;

        if (useGoogle()) {
            try {
                RouteMatrix m = new RouteMatrix(points.size(), false);
                List<GeoPoint> originPoints = origins.stream().map(points::get).toList();
                List<GeoPoint> destinationPoints = destinations.stream().map(points::get).toList();
                google.computeMatrix(originPoints, destinationPoints, settings.matrixRoutingPreference(), when,
                        (o, d, seconds, meters) -> m.set(origins.get(o), destinations.get(d), seconds, meters));
                succeeded();
                put(matrixCache, key, m);
                return m;
            } catch (RuntimeException e) {
                failed("computeRouteMatrix", e);
            }
        }
        return fallback.matrix(points, origins, destinations);
    }

    // ------------------------------------------------------------------ helpers

    private boolean useGoogle() {
        return google != null && !coolingDown();
    }

    private boolean coolingDown() {
        Instant f = lastFailureAt;
        return f != null && f.plusSeconds(settings.failureCooldownSeconds()).isAfter(Instant.now());
    }

    private void succeeded() {
        lastSuccessAt = Instant.now();
    }

    private void failed(String call, RuntimeException e) {
        lastFailureAt = Instant.now();
        lastError = call + ": " + e.getMessage();
        // the key travels in a header, so the message never contains it
        log.warn("Google Routes API {} failed, using estimates for {} s: {}", call,
                settings.failureCooldownSeconds(), e.getMessage());
    }

    /** Google rejects departure times in the past; null means "now". */
    private static Instant futureInstant(LocalDateTime departure) {
        if (departure == null) return null;
        Instant t = departure.atZone(ZoneId.systemDefault()).toInstant();
        Instant now = Instant.now();
        if (t.isBefore(now.plusSeconds(60))) return null;
        if (t.isAfter(now.plusSeconds(30L * 24 * 3600))) return null;
        return t;
    }

    private static String bucket(Instant when) {
        return when == null ? "now" : String.valueOf(when.getEpochSecond() / 300);
    }

    private static String keys(List<GeoPoint> points) {
        StringBuilder sb = new StringBuilder();
        for (GeoPoint p : points) sb.append(p.key()).append(';');
        return sb.toString();
    }

    private <T> T fromCache(Map<String, Cached<T>> cache, String key) {
        if (settings.cacheSeconds() <= 0) return null;
        Cached<T> c = cache.get(key);
        if (c == null) return null;
        if (c.at().plusSeconds(settings.cacheSeconds()).isBefore(Instant.now())) {
            cache.remove(key);
            return null;
        }
        return c.value();
    }

    private <T> void put(Map<String, Cached<T>> cache, String key, T value) {
        if (settings.cacheSeconds() <= 0) return;
        if (cache.size() >= MAX_CACHE_ENTRIES) {
            Instant cutoff = Instant.now().minusSeconds(settings.cacheSeconds());
            cache.entrySet().removeIf(e -> e.getValue().at().isBefore(cutoff));
            if (cache.size() >= MAX_CACHE_ENTRIES) cache.clear();
        }
        cache.put(key, new Cached<>(value, Instant.now()));
    }
}
