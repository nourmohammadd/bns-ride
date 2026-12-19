package com.bns.bnsride.maps.routing;

import java.util.Locale;

/** A latitude/longitude pair in decimal degrees (WGS84), the same format Google Maps and Flutter use. */
public record GeoPoint(double latitude, double longitude) {

    public GeoPoint {
        if (!isValid(latitude, longitude)) {
            throw new IllegalArgumentException("Invalid coordinates: " + latitude + "," + longitude);
        }
    }

    public static boolean isValid(double latitude, double longitude) {
        return Double.isFinite(latitude) && Double.isFinite(longitude)
                && latitude >= -90 && latitude <= 90
                && longitude >= -180 && longitude <= 180
                // 0,0 is what an uninitialised GPS value looks like, never a real pickup here
                && !(latitude == 0 && longitude == 0);
    }

    /** Null when either value is missing or invalid, so old rows without coordinates never throw. */
    public static GeoPoint ofNullable(Double latitude, Double longitude) {
        if (latitude == null || longitude == null || !isValid(latitude, longitude)) return null;
        return new GeoPoint(latitude, longitude);
    }

    /** Stable key rounded to about one metre, used for caching. */
    public String key() {
        return String.format(Locale.ROOT, "%.5f,%.5f", latitude, longitude);
    }
}
