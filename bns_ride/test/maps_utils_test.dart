import 'package:flutter_test/flutter_test.dart';
import 'package:bns_ride/core/utils/geo.dart';
import 'package:bns_ride/models/maps_models.dart';

// Google Maps integration (added): run with `flutter test`.
void main() {
  test('decodes Google\'s reference polyline', () {
    final points = decodePolyline('_p~iF~ps|U_ulLnnqC_mqNvxq`@');
    expect(points.length, 3);
    expect(points[0].latitude, closeTo(38.5, 1e-9));
    expect(points[0].longitude, closeTo(-120.2, 1e-9));
    expect(points[2].latitude, closeTo(43.252, 1e-9));
    expect(points[2].longitude, closeTo(-126.453, 1e-9));
    expect(decodePolyline(null), isEmpty);
  });

  test('bounds contain every point and never collapse to zero size', () {
    final b = boundsOf(decodePolyline('_p~iF~ps|U_ulLnnqC_mqNvxq`@'))!;
    expect(b.southwest.latitude, closeTo(38.5, 1e-9));
    expect(b.northeast.longitude, closeTo(-120.2, 1e-9));
    final single = boundsOf([defaultMapCenter])!;
    expect(single.northeast.latitude > single.southwest.latitude, isTrue);
    expect(boundsOf(const []), isNull);
  });

  test('formats road distances and durations', () {
    expect(formatDistance(850), '850 m');
    expect(formatDistance(12400), '12.4 km');
    expect(formatDuration(30), 'now');
    expect(formatDuration(240), '4 min');
    expect(formatDuration(3900), '1 h 05 min');
    expect(formatDistance(null), '—');
  });

  test('tracking response from an old trip without coordinates parses safely', () {
    final info = TrackingInfo.fromJson({
      'tripStatus': 'COMPLETED',
      'active': false,
      'sharing': false,
      'message': 'This trip is completed. Live tracking has ended',
      'pickedUp': true,
      'estimated': false,
      'pollSeconds': 4,
    });
    expect(info.active, isFalse);
    expect(info.driver, isNull);
    expect(info.destination, isNull);
    expect(info.stops, isEmpty);
  });
}
