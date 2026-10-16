import 'trip.dart';

class Booking {
  final int id;
  final String status;
  final Trip trip;

  const Booking({required this.id, required this.status, required this.trip});

  factory Booking.fromJson(Map<String, dynamic> j) {
    return Booking(
      id: (j['id'] as num).toInt(),
      status: j['status'] as String,
      trip: Trip.fromJson(j['trip'] as Map<String, dynamic>),
    );
  }
}
