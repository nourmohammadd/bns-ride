class TripBooking {
  final int id;
  final String status;
  final String passengerName;
  final String? attendance;

  const TripBooking({
    required this.id,
    required this.status,
    required this.passengerName,
    this.attendance,
  });

  factory TripBooking.fromJson(Map<String, dynamic> j) {
    return TripBooking(
      id: (j['id'] as num).toInt(),
      status: j['status'] as String,
      passengerName: j['passengerName'] as String,
      attendance: j['attendance'] as String?,
    );
  }
}
