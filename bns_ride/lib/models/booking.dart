import 'trip.dart';

class Booking {
  final int id;
  final String? meeting;
  final String status;
  final Trip trip;

  const Booking({required this.id, this.meeting, required this.status, required this.trip});

  factory Booking.fromJson(Map<String, dynamic> j) {
    return Booking(
      meeting: j['meeting'] as String?,
      id: (j['id'] as num).toInt(),
      status: j['status'] as String,
      trip: Trip.fromJson(j['trip'] as Map<String, dynamic>),
    );
  }
}

