package com.bns.bnsride.maps.routing;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Offline fallback used only when the Google Routes API key is missing or Google is unreachable.
 * Straight-line distance times a road factor, at an average city speed (same idea as the
 * existing commute Roads estimate). Every result built from it is flagged estimated=true so the
 * app can say "approximate" instead of pretending these are road values.
 */
public final class EstimatedRouting {

    private final double roadFactor;
    private final double speedKmh;

    public EstimatedRouting(double roadFactor, double speedKmh) {
        if (roadFactor < 1 || !Double.isFinite(roadFactor)) throw new IllegalArgumentException("roadFactor must be >= 1");
        if (speedKmh <= 0 || !Double.isFinite(speedKmh)) throw new IllegalArgumentException("speedKmh must be > 0");
        this.roadFactor = roadFactor;
        this.speedKmh = speedKmh;
    }

    public long meters(GeoPoint a, GeoPoint b) {
        return Math.round(GeoMath.haversineMeters(a, b) * roadFactor);
    }

    public long seconds(long meters) {
        return (long) Math.ceil(meters / 1000.0 / speedKmh * 3600);
    }

    public RouteMatrix matrix(List<GeoPoint> points, Collection<Integer> origins, Collection<Integer> destinations) {
        RouteMatrix m = new RouteMatrix(points.size(), true);
        for (int i : origins) {
            for (int j : destinations) {
                long meters = meters(points.get(i), points.get(j));
                m.set(i, j, seconds(meters), meters);
            }
        }
        return m;
    }

    public RouteResult route(GeoPoint origin, GeoPoint destination, List<GeoPoint> intermediates) {
        List<GeoPoint> path = new ArrayList<>();
        path.add(origin);
        if (intermediates != null) path.addAll(intermediates);
        path.add(destination);
        List<Long> legDurations = new ArrayList<>();
        List<Long> legDistances = new ArrayList<>();
        long totalMeters = 0;
        long totalSeconds = 0;
        for (int i = 1; i < path.size(); i++) {
            long meters = meters(path.get(i - 1), path.get(i));
            long seconds = seconds(meters);
            legDistances.add(meters);
            legDurations.add(seconds);
            totalMeters += meters;
            totalSeconds += seconds;
        }
        return new RouteResult(totalMeters, totalSeconds, PolylineCodec.encode(path), legDurations, legDistances, true);
    }
}
