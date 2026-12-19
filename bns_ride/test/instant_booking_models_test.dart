import 'package:flutter_test/flutter_test.dart';
import 'package:bns_ride/models/maps_models.dart';

// Instant Booking (added): driver card parsing. Run with `flutter test`.
void main() {
  final tripJson = <String, dynamic>{
    'id': 7,
    'fromLocation': 'Ramallah City Center',
    'toLocation': 'Birzeit University',
    'departureTime': '2026-11-08T08:00:00',
    'totalSeats': 3,
    'availableSeats': 3,
    'femaleOnly': false,
    'status': 'OPEN',
    'driverName': 'Rania',
    'driverRating': 4.9,
    'driverRatingCount': 143,
    'rideType': 'INSTANT',
  };

  test('a ride option carries the driver card from the instant search', () {
    final o = RideOption.fromJson({
      'trip': tripJson,
      'match': {'suitable': true, 'score': 0.9, 'driverToPickupSeconds': 240, 'driverToPickupMeters': 800},
      'driver': {
        'gender': 'FEMALE',
        'verified': true,
        'vehicle': {'make': 'Toyota', 'model': 'Corolla', 'year': 2021, 'color': 'Red', 'seats': 4},
        'approximatePosition': {'latitude': 31.904, 'longitude': 35.203, 'label': 'Driver (approximate)'},
      },
    });
    expect(o.trip.isInstant, isTrue);
    expect(o.driver!.isFemale, isTrue);
    expect(o.driver!.verified, isTrue);
    expect(o.driver!.vehicle!.title, 'Toyota Corolla · 2021');
    expect(o.driver!.vehicle!.summary, 'Toyota Corolla · Red');
    expect(o.driver!.approximatePosition!.latitude, closeTo(31.904, 1e-9));
    expect(o.match!.driverToPickupSeconds, 240);
  });

  test('older servers without a driver card still parse', () {
    final o = RideOption.fromJson({'trip': tripJson});
    expect(o.driver, isNull);
    expect(o.match, isNull);
  });

  test('the plate appears in the tracking summary once the server sends it', () {
    final v = VehicleInfo.fromJson({'make': 'Kia', 'model': 'Sportage', 'color': 'Navy', 'plateNumber': 'WB4821'})!;
    expect(v.title, 'Kia Sportage');
    expect(v.summary, 'Kia Sportage · Navy · WB4821');
    expect(const VehicleInfo().title, 'Vehicle');
    expect(VehicleInfo.fromJson(null), isNull);
  });
}
