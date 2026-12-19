package com.bns.bnsride.maps.routing;

import java.util.List;

/**
 * Straight-line geometry helpers.
 *
 * These are only used for cheap pre-filtering (is a pickup anywhere near the driver's route?) and
 * for the offline fallback. Every matching decision and every ETA uses road durations from the
 * Google Routes API.
 */
public final class GeoMath {

    public static final double EARTH_RADIUS_METERS = 6_371_008.8;

    private GeoMath() {
    }

    public static double haversineMeters(GeoPoint a, GeoPoint b) {
        double lat1 = Math.toRadians(a.latitude());
        double lat2 = Math.toRadians(b.latitude());
        double dLat = lat2 - lat1;
        double dLng = Math.toRadians(b.longitude() - a.longitude());
        double h = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(lat1) * Math.cos(lat2) * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return 2 * EARTH_RADIUS_METERS * Math.asin(Math.min(1, Math.sqrt(h)));
    }

    /**
     * Shortest distance from p to the segment a-b, using a local flat projection around p.
     * Accurate to well under 1% for the city-scale distances this app deals with.
     */
    public static double distanceToSegmentMeters(GeoPoint p, GeoPoint a, GeoPoint b) {
        double cos = Math.cos(Math.toRadians(p.latitude()));
        double k = Math.toRadians(1) * EARTH_RADIUS_METERS;
        double ax = (a.longitude() - p.longitude()) * cos * k;
        double ay = (a.latitude() - p.latitude()) * k;
        double bx = (b.longitude() - p.longitude()) * cos * k;
        double by = (b.latitude() - p.latitude()) * k;
        double dx = bx - ax;
        double dy = by - ay;
        double lengthSquared = dx * dx + dy * dy;
        double t = lengthSquared == 0 ? 0 : -(ax * dx + ay * dy) / lengthSquared;
        t = Math.max(0, Math.min(1, t));
        double cx = ax + t * dx;
        double cy = ay + t * dy;
        return Math.sqrt(cx * cx + cy * cy);
    }

    /** Shortest distance from p to a path (a decoded route polyline). */
    public static double distanceToPathMeters(GeoPoint p, List<GeoPoint> path) {
        if (path == null || path.isEmpty()) return Double.POSITIVE_INFINITY;
        if (path.size() == 1) return haversineMeters(p, path.get(0));
        double best = Double.POSITIVE_INFINITY;
        for (int i = 1; i < path.size(); i++) {
            best = Math.min(best, distanceToSegmentMeters(p, path.get(i - 1), path.get(i)));
        }
        return best;
    }
}
