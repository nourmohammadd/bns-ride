package com.bns.bnsride.maps;

import com.bns.bnsride.maps.matching.MatchingConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Every Google Maps / matching / tracking setting in one place, read from application.properties.
 * All of them have defaults, so an existing application.properties keeps working unchanged
 * (without a Routes API key the app falls back to clearly-labelled estimates).
 */
@Component
public class MapsSettings {

    // ---- Google Routes API ----
    private final String routesApiKey;
    private final String routesBaseUrl;
    private final int timeoutSeconds;
    private final String routingPreference;
    private final String matrixRoutingPreference;
    private final int cacheSeconds;
    private final int failureCooldownSeconds;
    private final double fallbackRoadFactor;
    private final double fallbackSpeedKmh;

    // ---- matching ----
    private final MatchingConfig matching;

    // ---- instant rides ----
    private final int instantMaxLeadMinutes;
    private final double instantSearchRadiusMeters;

    // ---- live tracking ----
    private final int driverUpdateIntervalSeconds;
    private final int minUpdateGapSeconds;
    private final int staleAfterSeconds;
    private final double maxAccuracyMeters;
    private final int etaRefreshSeconds;
    private final double etaRefreshDistanceMeters;
    private final long reorderMinGainSeconds;
    private final int locationMaxAgeMinutes;
    private final int passengerPollSeconds;

    // ---- abuse protection for endpoints that cost Google API money ----
    private final int routeRequestsPerMinute;
    private final int searchRequestsPerMinute;

    public MapsSettings(
            @Value("${app.maps.routes-api-key:}") String routesApiKey,
            @Value("${app.maps.routes-base-url:https://routes.googleapis.com}") String routesBaseUrl,
            @Value("${app.maps.timeout-seconds:10}") int timeoutSeconds,
            @Value("${app.maps.routing-preference:TRAFFIC_AWARE}") String routingPreference,
            @Value("${app.maps.matrix-routing-preference:}") String matrixRoutingPreference,
            @Value("${app.maps.cache-seconds:120}") int cacheSeconds,
            @Value("${app.maps.failure-cooldown-seconds:60}") int failureCooldownSeconds,
            @Value("${app.maps.fallback-road-factor:1.35}") double fallbackRoadFactor,
            @Value("${app.maps.fallback-speed-kmh:25}") double fallbackSpeedKmh,

            @Value("${app.match.max-candidates:12}") int maxCandidates,
            @Value("${app.match.max-route-offset-meters:2000}") double maxRouteOffsetMeters,
            @Value("${app.match.max-detour-seconds:600}") long maxDetourSeconds,
            @Value("${app.match.max-total-detour-seconds:1200}") long maxTotalDetourSeconds,
            @Value("${app.match.max-detour-meters:8000}") long maxDetourMeters,
            @Value("${app.match.pickup-tolerance-seconds:900}") long pickupToleranceSeconds,
            @Value("${app.match.max-farther-than-origin-seconds:120}") long maxFartherThanOriginSeconds,
            @Value("${app.match.min-score:0.15}") double minScore,
            @Value("${app.match.weight.detour-time:0.35}") double weightDetourTime,
            @Value("${app.match.weight.route-offset:0.20}") double weightRouteOffset,
            @Value("${app.match.weight.pickup-time:0.20}") double weightPickupTime,
            @Value("${app.match.weight.detour-distance:0.15}") double weightDetourDistance,
            @Value("${app.match.weight.destination:0.10}") double weightDestination,
            @Value("${app.match.weight.seats:0.05}") double weightSeats,
            @Value("${app.match.greedy-detour-weight:0.5}") double greedyDetourWeight,
            @Value("${app.match.use-two-opt:true}") boolean useTwoOpt,
            @Value("${app.match.dwell-seconds:60}") long dwellSeconds,
            @Value("${app.match.same-place-meters:300}") double samePlaceMeters,
            @Value("${app.match.max-stops:20}") int maxStops,

            @Value("${app.instant.max-lead-minutes:30}") int instantMaxLeadMinutes,
            @Value("${app.instant.search-radius-meters:15000}") double instantSearchRadiusMeters,

            @Value("${app.tracking.driver-update-interval-seconds:5}") int driverUpdateIntervalSeconds,
            @Value("${app.tracking.min-update-gap-seconds:2}") int minUpdateGapSeconds,
            @Value("${app.tracking.stale-after-seconds:30}") int staleAfterSeconds,
            @Value("${app.tracking.max-accuracy-meters:150}") double maxAccuracyMeters,
            @Value("${app.tracking.eta-refresh-seconds:30}") int etaRefreshSeconds,
            @Value("${app.tracking.eta-refresh-distance-meters:200}") double etaRefreshDistanceMeters,
            @Value("${app.tracking.reorder-min-gain-seconds:60}") long reorderMinGainSeconds,
            @Value("${app.tracking.location-max-age-minutes:10}") int locationMaxAgeMinutes,
            @Value("${app.tracking.passenger-poll-seconds:4}") int passengerPollSeconds,

            @Value("${app.maps.route-requests-per-minute:30}") int routeRequestsPerMinute,
            @Value("${app.maps.search-requests-per-minute:20}") int searchRequestsPerMinute
    ) {
        this.routesApiKey = routesApiKey == null ? "" : routesApiKey.trim();
        this.routesBaseUrl = stripSlash(routesBaseUrl);
        this.timeoutSeconds = Math.max(1, timeoutSeconds);
        this.routingPreference = preference(routingPreference, "app.maps.routing-preference");
        this.matrixRoutingPreference = matrixRoutingPreference == null || matrixRoutingPreference.isBlank()
                ? this.routingPreference
                : preference(matrixRoutingPreference, "app.maps.matrix-routing-preference");
        this.cacheSeconds = Math.max(0, cacheSeconds);
        this.failureCooldownSeconds = Math.max(0, failureCooldownSeconds);
        this.fallbackRoadFactor = fallbackRoadFactor;
        this.fallbackSpeedKmh = fallbackSpeedKmh;

        this.matching = new MatchingConfig(maxCandidates, maxRouteOffsetMeters, maxDetourSeconds, maxTotalDetourSeconds,
                maxDetourMeters, pickupToleranceSeconds, maxFartherThanOriginSeconds, minScore,
                weightDetourTime, weightRouteOffset, weightPickupTime, weightDetourDistance, weightDestination,
                weightSeats, greedyDetourWeight, useTwoOpt, dwellSeconds, samePlaceMeters, maxStops);

        if (instantMaxLeadMinutes < 1) throw new IllegalArgumentException("app.instant.max-lead-minutes must be >= 1");
        this.instantMaxLeadMinutes = instantMaxLeadMinutes;
        this.instantSearchRadiusMeters = instantSearchRadiusMeters;

        this.driverUpdateIntervalSeconds = Math.max(1, driverUpdateIntervalSeconds);
        this.minUpdateGapSeconds = Math.max(0, minUpdateGapSeconds);
        this.staleAfterSeconds = Math.max(5, staleAfterSeconds);
        this.maxAccuracyMeters = maxAccuracyMeters;
        this.etaRefreshSeconds = Math.max(5, etaRefreshSeconds);
        this.etaRefreshDistanceMeters = Math.max(0, etaRefreshDistanceMeters);
        this.reorderMinGainSeconds = Math.max(0, reorderMinGainSeconds);
        this.locationMaxAgeMinutes = Math.max(1, locationMaxAgeMinutes);
        this.passengerPollSeconds = Math.max(2, passengerPollSeconds);

        this.routeRequestsPerMinute = Math.max(1, routeRequestsPerMinute);
        this.searchRequestsPerMinute = Math.max(1, searchRequestsPerMinute);
    }

    private static String stripSlash(String url) {
        String u = url == null || url.isBlank() ? "https://routes.googleapis.com" : url.trim();
        return u.endsWith("/") ? u.substring(0, u.length() - 1) : u;
    }

    private static String preference(String value, String name) {
        String v = value == null ? "" : value.trim().toUpperCase();
        if (!v.equals("TRAFFIC_UNAWARE") && !v.equals("TRAFFIC_AWARE") && !v.equals("TRAFFIC_AWARE_OPTIMAL")) {
            throw new IllegalArgumentException(name + " must be TRAFFIC_UNAWARE, TRAFFIC_AWARE or TRAFFIC_AWARE_OPTIMAL");
        }
        return v;
    }

    public boolean routesApiConfigured() { return !routesApiKey.isEmpty(); }
    public String routesApiKey() { return routesApiKey; }
    public String routesBaseUrl() { return routesBaseUrl; }
    public int timeoutSeconds() { return timeoutSeconds; }
    public String routingPreference() { return routingPreference; }
    public String matrixRoutingPreference() { return matrixRoutingPreference; }
    public int cacheSeconds() { return cacheSeconds; }
    public int failureCooldownSeconds() { return failureCooldownSeconds; }
    public double fallbackRoadFactor() { return fallbackRoadFactor; }
    public double fallbackSpeedKmh() { return fallbackSpeedKmh; }

    public MatchingConfig matching() { return matching; }

    public int instantMaxLeadMinutes() { return instantMaxLeadMinutes; }
    public double instantSearchRadiusMeters() { return instantSearchRadiusMeters; }

    public int driverUpdateIntervalSeconds() { return driverUpdateIntervalSeconds; }
    public int minUpdateGapSeconds() { return minUpdateGapSeconds; }
    public int staleAfterSeconds() { return staleAfterSeconds; }
    public double maxAccuracyMeters() { return maxAccuracyMeters; }
    public int etaRefreshSeconds() { return etaRefreshSeconds; }
    public double etaRefreshDistanceMeters() { return etaRefreshDistanceMeters; }
    public long reorderMinGainSeconds() { return reorderMinGainSeconds; }
    public int locationMaxAgeMinutes() { return locationMaxAgeMinutes; }
    public int passengerPollSeconds() { return passengerPollSeconds; }

    public int routeRequestsPerMinute() { return routeRequestsPerMinute; }
    public int searchRequestsPerMinute() { return searchRequestsPerMinute; }
}
