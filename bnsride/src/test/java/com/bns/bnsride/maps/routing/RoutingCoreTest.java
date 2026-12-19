package com.bns.bnsride.maps.routing;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RoutingCoreTest {

    @Test
    void decodesGooglesReferencePolyline() {
        // the example from Google's "Encoded Polyline Algorithm Format" documentation
        List<GeoPoint> points = PolylineCodec.decode("_p~iF~ps|U_ulLnnqC_mqNvxq`@");
        assertEquals(3, points.size());
        assertEquals(38.5, points.get(0).latitude(), 1e-9);
        assertEquals(-120.2, points.get(0).longitude(), 1e-9);
        assertEquals(40.7, points.get(1).latitude(), 1e-9);
        assertEquals(-120.95, points.get(1).longitude(), 1e-9);
        assertEquals(43.252, points.get(2).latitude(), 1e-9);
        assertEquals(-126.453, points.get(2).longitude(), 1e-9);
    }

    @Test
    void encodeDecodeRoundTrip() {
        List<GeoPoint> path = List.of(new GeoPoint(31.9582, 35.1809), new GeoPoint(31.9376, 35.2033),
                new GeoPoint(31.9038, 35.2034));
        String encoded = PolylineCodec.encode(path);
        assertEquals("_p~iF~ps|U_ulLnnqC_mqNvxq`@",
                PolylineCodec.encode(List.of(new GeoPoint(38.5, -120.2), new GeoPoint(40.7, -120.95),
                        new GeoPoint(43.252, -126.453))));
        List<GeoPoint> back = PolylineCodec.decode(encoded);
        assertEquals(3, back.size());
        for (int i = 0; i < 3; i++) {
            assertEquals(path.get(i).latitude(), back.get(i).latitude(), 1e-5);
            assertEquals(path.get(i).longitude(), back.get(i).longitude(), 1e-5);
        }
    }

    @Test
    void haversineBirzeitToRamallahIsAboutSixKilometres() {
        double m = GeoMath.haversineMeters(new GeoPoint(31.9582, 35.1809), new GeoPoint(31.9038, 35.2034));
        assertTrue(m > 6000 && m < 6700, "got " + m);
    }

    @Test
    void distanceToSegmentIsPerpendicularInsideAndEndpointOutside() {
        GeoPoint a = new GeoPoint(31.90, 35.20);
        GeoPoint b = new GeoPoint(31.96, 35.20);
        GeoPoint beside = new GeoPoint(31.93, 35.21);       // about 945 m east of the segment
        GeoPoint beyond = new GeoPoint(31.98, 35.20);       // past the b end
        assertEquals(GeoMath.haversineMeters(beside, new GeoPoint(31.93, 35.20)),
                GeoMath.distanceToSegmentMeters(beside, a, b), 5);
        assertEquals(GeoMath.haversineMeters(beyond, b), GeoMath.distanceToSegmentMeters(beyond, a, b), 5);
        assertEquals(0, GeoMath.distanceToPathMeters(a, List.of(a, b)), 1e-6);
    }

    @Test
    void rejectsInvalidAndMissingCoordinates() {
        assertNull(GeoPoint.ofNullable(null, 35.2));
        assertNull(GeoPoint.ofNullable(95.0, 35.2));
        assertNull(GeoPoint.ofNullable(0.0, 0.0));
        assertNull(GeoPoint.ofNullable(Double.NaN, 1.0));
        assertNotNull(GeoPoint.ofNullable(31.9, 35.2));
        assertThrows(IllegalArgumentException.class, () -> new GeoPoint(120, 0));
    }

    @Test
    void estimatedMatrixFillsOnlyRequestedPairsAndIsFlagged() {
        EstimatedRouting estimate = new EstimatedRouting(1.35, 25);
        List<GeoPoint> pts = List.of(new GeoPoint(31.9582, 35.1809), new GeoPoint(31.9038, 35.2034),
                new GeoPoint(31.9376, 35.2033));
        RouteMatrix m = estimate.matrix(pts, List.of(0, 2), List.of(1));
        assertTrue(m.estimated());
        assertTrue(m.reachable(0, 1));
        assertTrue(m.reachable(2, 1));
        assertFalse(m.reachable(1, 0));
        assertTrue(m.duration(0, 1) > 0);
        RouteResult r = estimate.route(pts.get(0), pts.get(1), List.of(pts.get(2)));
        assertEquals(2, r.legDurationsSeconds().size());
        assertTrue(r.estimated());
        assertEquals(3, PolylineCodec.decode(r.encodedPolyline()).size());
    }

    @Test
    void parsesGoogleDurations() {
        assertEquals(754, GoogleRoutesClient.seconds("754s"));
        assertEquals(13, GoogleRoutesClient.seconds("12.5s"));
        assertEquals(0, GoogleRoutesClient.seconds(null));
        assertEquals(0, GoogleRoutesClient.seconds("garbage"));
    }
}
