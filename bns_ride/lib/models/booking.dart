import 'trip.dart';

class Booking {
  final int id;
  final String? meeting;
  final String status;
  final Trip trip;
  // Google Maps (added): the passenger's own pickup / drop-off, null for older bookings
  final double? pickupLatitude;
  final double? pickupLongitude;
  final String? pickupLabel;
  final double? dropoffLatitude;
  final double? dropoffLongitude;
  final String? dropoffLabel;

  const Booking({
    required this.id,
    this.meeting,
    required this.status,
    required this.trip,
    this.pickupLatitude,
    this.pickupLongitude,
    this.pickupLabel,
    this.dropoffLatitude,
    this.dropoffLongitude,
    this.dropoffLabel,
  });

  factory Booking.fromJson(Map<String, dynamic> j) {
    return Booking(
      meeting: j['meeting'] as String?,
      id: (j['id'] as num).toInt(),
      status: j['status'] as String,
      trip: Trip.fromJson(j['trip'] as Map<String, dynamic>),
      pickupLatitude: (j['pickupLatitude'] as num?)?.toDouble(),
      pickupLongitude: (j['pickupLongitude'] as num?)?.toDouble(),
      pickupLabel: j['pickupLabel'] as String?,
      dropoffLatitude: (j['dropoffLatitude'] as num?)?.toDouble(),
      dropoffLongitude: (j['dropoffLongitude'] as num?)?.toDouble(),
      dropoffLabel: j['dropoffLabel'] as String?,
    );
  }
}

