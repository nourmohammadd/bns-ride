import 'package:google_maps_flutter/google_maps_flutter.dart';

// Google Maps helpers (added).

/// Decodes a Google encoded polyline (the format the backend returns from the Routes API).
List<LatLng> decodePolyline(String? encoded) {
  final points = <LatLng>[];
  if (encoded == null || encoded.isEmpty) return points;
  int index = 0;
  int lat = 0;
  int lng = 0;
  while (index < encoded.length) {
    int shift = 0;
    int result = 0;
    int b;
    do {
      if (index >= encoded.length) return points;
      b = encoded.codeUnitAt(index++) - 63;
      result |= (b & 0x1f) << shift;
      shift += 5;
    } while (b >= 0x20);
    lat += (result & 1) != 0 ? ~(result >> 1) : (result >> 1);

    shift = 0;
    result = 0;
    do {
      if (index >= encoded.length) return points;
      b = encoded.codeUnitAt(index++) - 63;
      result |= (b & 0x1f) << shift;
      shift += 5;
    } while (b >= 0x20);
    lng += (result & 1) != 0 ? ~(result >> 1) : (result >> 1);

    points.add(LatLng(lat / 1e5, lng / 1e5));
  }
  return points;
}

/// Bounds that contain every point (null when the list is empty).
LatLngBounds? boundsOf(Iterable<LatLng> points) {
  double? minLat, maxLat, minLng, maxLng;
  for (final p in points) {
    minLat = minLat == null || p.latitude < minLat ? p.latitude : minLat;
    maxLat = maxLat == null || p.latitude > maxLat ? p.latitude : maxLat;
    minLng = minLng == null || p.longitude < minLng ? p.longitude : minLng;
    maxLng = maxLng == null || p.longitude > maxLng ? p.longitude : maxLng;
  }
  if (minLat == null || maxLat == null || minLng == null || maxLng == null) {
    return null;
  }
  // a single point still needs a small box to zoom to
  if (maxLat - minLat < 0.002) {
    minLat -= 0.001;
    maxLat += 0.001;
  }
  if (maxLng - minLng < 0.002) {
    minLng -= 0.001;
    maxLng += 0.001;
  }
  return LatLngBounds(
    southwest: LatLng(minLat, minLng),
    northeast: LatLng(maxLat, maxLng),
  );
}

/// "850 m" / "12.4 km"
String formatDistance(num? meters) {
  if (meters == null) return '—';
  if (meters < 1000) return '${meters.round()} m';
  return '${(meters / 1000).toStringAsFixed(1)} km';
}

/// "4 min" / "1 h 05 min"
String formatDuration(num? seconds) {
  if (seconds == null) return '—';
  final minutes = (seconds / 60).round();
  if (minutes < 1) return 'now';
  if (minutes < 60) return '$minutes min';
  final h = minutes ~/ 60;
  final m = minutes % 60;
  return '$h h ${m.toString().padLeft(2, '0')} min';
}

/// Birzeit campus, the default camera position when nothing better is known.
const LatLng defaultMapCenter = LatLng(31.9582, 35.1809);
