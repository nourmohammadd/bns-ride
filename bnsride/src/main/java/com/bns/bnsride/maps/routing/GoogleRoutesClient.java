package com.bns.bnsride.maps.routing;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Minimal client for the Google Routes API (v2):
 * <ul>
 *   <li>POST /directions/v2:computeRoutes - one route with polyline, distance, duration and legs</li>
 *   <li>POST /distanceMatrix/v2:computeRouteMatrix - road durations/distances between many points</li>
 * </ul>
 * The key is sent only in the X-Goog-Api-Key header from this server. It is never logged, never put
 * in a URL, and never sent to the mobile app.
 */
public class GoogleRoutesClient {

    private static final String ROUTES_FIELD_MASK =
            "routes.distanceMeters,routes.duration,routes.polyline.encodedPolyline,routes.legs.distanceMeters,routes.legs.duration";
    private static final String MATRIX_FIELD_MASK =
            "originIndex,destinationIndex,duration,distanceMeters,status,condition";

    private final RestClient client;
    private final String apiKey;
    private final String baseUrl;

    public GoogleRoutesClient(String apiKey, String baseUrl, int timeoutSeconds) {
        if (apiKey == null || apiKey.isBlank()) throw new IllegalArgumentException("Routes API key is empty");
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(timeoutSeconds * 1000);
        factory.setReadTimeout(timeoutSeconds * 1000);
        this.client = RestClient.builder().requestFactory(factory).build();
        this.apiKey = apiKey;
        this.baseUrl = baseUrl;
    }

    /** Elements Google allows in one matrix request for this routing preference. */
    public static int maxMatrixElements(String preference) {
        return "TRAFFIC_AWARE_OPTIMAL".equals(preference) ? 100 : 625;
    }

    public RouteResult computeRoute(GeoPoint origin, GeoPoint destination, List<GeoPoint> intermediates,
                                    String preference, Instant departure) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("origin", waypoint(origin));
        body.put("destination", waypoint(destination));
        if (intermediates != null && !intermediates.isEmpty()) {
            body.put("intermediates", intermediates.stream().map(GoogleRoutesClient::waypoint).toList());
        }
        body.put("travelMode", "DRIVE");
        body.put("routingPreference", preference);
        if (departure != null && !"TRAFFIC_UNAWARE".equals(preference)) {
            body.put("departureTime", departure.truncatedTo(ChronoUnit.SECONDS).toString());
        }
        body.put("computeAlternativeRoutes", false);
        body.put("units", "METRIC");

        RoutesResponse response;
        try {
            response = client.post()
                    .uri(baseUrl + "/directions/v2:computeRoutes")
                    .header("X-Goog-Api-Key", apiKey)
                    .header("X-Goog-FieldMask", ROUTES_FIELD_MASK)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(RoutesResponse.class);
        } catch (RestClientResponseException e) {
            throw new RoutesApiException(describe(e), e);
        }
        if (response == null || response.routes() == null || response.routes().isEmpty()) {
            throw new RoutesApiException("Google returned no route between these points");
        }
        RouteJson route = response.routes().get(0);
        List<Long> legDurations = new ArrayList<>();
        List<Long> legDistances = new ArrayList<>();
        if (route.legs() != null) {
            for (LegJson leg : route.legs()) {
                legDurations.add(seconds(leg.duration()));
                legDistances.add(leg.distanceMeters() == null ? 0 : leg.distanceMeters());
            }
        }
        String polyline = route.polyline() == null ? null : route.polyline().encodedPolyline();
        return new RouteResult(route.distanceMeters() == null ? 0 : route.distanceMeters(),
                seconds(route.duration()), polyline, legDurations, legDistances, false);
    }

    /** Fills sink with every reachable origin/destination pair. Indexes are positions in the two lists. */
    public void computeMatrix(List<GeoPoint> origins, List<GeoPoint> destinations, String preference,
                              Instant departure, MatrixSink sink) {
        int maxElements = maxMatrixElements(preference);
        if (destinations.isEmpty() || origins.isEmpty()) return;
        if (destinations.size() > maxElements) {
            throw new RoutesApiException("Too many destinations for one Route Matrix request");
        }
        int chunk = Math.max(1, maxElements / destinations.size());
        for (int from = 0; from < origins.size(); from += chunk) {
            List<GeoPoint> part = origins.subList(from, Math.min(origins.size(), from + chunk));
            requestMatrix(part, from, destinations, preference, departure, sink);
        }
    }

    private void requestMatrix(List<GeoPoint> origins, int originOffset, List<GeoPoint> destinations,
                               String preference, Instant departure, MatrixSink sink) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("origins", origins.stream().map(p -> Map.of("waypoint", waypoint(p))).toList());
        body.put("destinations", destinations.stream().map(p -> Map.of("waypoint", waypoint(p))).toList());
        body.put("travelMode", "DRIVE");
        body.put("routingPreference", preference);
        if (departure != null && !"TRAFFIC_UNAWARE".equals(preference)) {
            body.put("departureTime", departure.truncatedTo(ChronoUnit.SECONDS).toString());
        }

        MatrixElement[] elements;
        try {
            elements = client.post()
                    .uri(baseUrl + "/distanceMatrix/v2:computeRouteMatrix")
                    .header("X-Goog-Api-Key", apiKey)
                    .header("X-Goog-FieldMask", MATRIX_FIELD_MASK)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(MatrixElement[].class);
        } catch (RestClientResponseException e) {
            throw new RoutesApiException(describe(e), e);
        }
        if (elements == null) throw new RoutesApiException("Google returned an empty Route Matrix");

        for (MatrixElement el : elements) {
            if (el == null) continue;
            if (el.status() != null && el.status().code() != null && el.status().code() != 0) continue;
            if (el.condition() != null && !"ROUTE_EXISTS".equals(el.condition())) continue;
            if (el.duration() == null) continue;
            // proto3 JSON leaves out zero values, so a missing index means 0
            int o = el.originIndex() == null ? 0 : el.originIndex();
            int d = el.destinationIndex() == null ? 0 : el.destinationIndex();
            long meters = el.distanceMeters() == null ? 0 : el.distanceMeters();
            sink.accept(originOffset + o, d, seconds(el.duration()), meters);
        }
    }

    private static Map<String, Object> waypoint(GeoPoint p) {
        return Map.of("location", Map.of("latLng", Map.of("latitude", p.latitude(), "longitude", p.longitude())));
    }

    /** Google durations are strings like "754s" or "12.5s". */
    static long seconds(String duration) {
        if (duration == null || duration.isBlank()) return 0;
        String s = duration.trim();
        if (s.endsWith("s")) s = s.substring(0, s.length() - 1);
        try {
            return Math.round(Double.parseDouble(s));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String describe(RestClientResponseException e) {
        String body = e.getResponseBodyAsString();
        if (body != null && body.length() > 300) body = body.substring(0, 300) + "...";
        return "Routes API HTTP " + e.getStatusCode().value() + (body == null || body.isBlank() ? "" : ": " + body);
    }

    @FunctionalInterface
    public interface MatrixSink {
        void accept(int originIndex, int destinationIndex, long durationSeconds, long distanceMeters);
    }

    public static class RoutesApiException extends RuntimeException {
        public RoutesApiException(String message) {
            super(message);
        }

        public RoutesApiException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    // ---- response shapes (only the fields requested through the field masks) ----

    @JsonIgnoreProperties(ignoreUnknown = true)
    record RoutesResponse(List<RouteJson> routes) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record RouteJson(Long distanceMeters, String duration, PolylineJson polyline, List<LegJson> legs) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record PolylineJson(String encodedPolyline) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record LegJson(Long distanceMeters, String duration) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record MatrixElement(Integer originIndex, Integer destinationIndex, String duration, Long distanceMeters,
                         StatusJson status, String condition) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record StatusJson(Integer code, String message) {
    }
}
