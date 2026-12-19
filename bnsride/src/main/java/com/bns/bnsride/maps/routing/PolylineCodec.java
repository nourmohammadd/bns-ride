package com.bns.bnsride.maps.routing;

import java.util.ArrayList;
import java.util.List;

/**
 * Google's encoded polyline format (precision 1e5), the format returned by the Routes API in
 * routes.polyline.encodedPolyline. The Flutter app decodes the same string to draw the route.
 */
public final class PolylineCodec {

    private PolylineCodec() {
    }

    public static List<GeoPoint> decode(String encoded) {
        List<GeoPoint> points = new ArrayList<>();
        if (encoded == null || encoded.isEmpty()) return points;
        int index = 0;
        int lat = 0;
        int lng = 0;
        int length = encoded.length();
        while (index < length) {
            int[] result = next(encoded, index);
            lat += result[0];
            index = result[1];
            if (index >= length) break;
            result = next(encoded, index);
            lng += result[0];
            index = result[1];
            double latitude = lat / 1e5;
            double longitude = lng / 1e5;
            if (GeoPoint.isValid(latitude, longitude)) {
                points.add(new GeoPoint(latitude, longitude));
            }
        }
        return points;
    }

    private static int[] next(String encoded, int index) {
        int shift = 0;
        int result = 0;
        int b;
        do {
            if (index >= encoded.length()) {
                throw new IllegalArgumentException("Truncated polyline");
            }
            b = encoded.charAt(index++) - 63;
            result |= (b & 0x1f) << shift;
            shift += 5;
        } while (b >= 0x20);
        int delta = (result & 1) != 0 ? ~(result >> 1) : (result >> 1);
        return new int[]{delta, index};
    }

    public static String encode(List<GeoPoint> points) {
        StringBuilder out = new StringBuilder();
        long lastLat = 0;
        long lastLng = 0;
        for (GeoPoint p : points) {
            long lat = Math.round(p.latitude() * 1e5);
            long lng = Math.round(p.longitude() * 1e5);
            write(out, lat - lastLat);
            write(out, lng - lastLng);
            lastLat = lat;
            lastLng = lng;
        }
        return out.toString();
    }

    private static void write(StringBuilder out, long value) {
        long v = value < 0 ? ~(value << 1) : (value << 1);
        while (v >= 0x20) {
            out.append((char) ((0x20 | (v & 0x1f)) + 63));
            v >>= 5;
        }
        out.append((char) (v + 63));
    }
}
