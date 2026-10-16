class TripBooking {
  final int id;
  final String status;
  final String passengerName;

  const TripBooking({
    required this.id,
    required this.status,
    required this.passengerName,
  });

  factory TripBooking.fromJson(Map<String, dynamic> j) {
    return TripBooking(
      id: (j['id'] as num).toInt(),
      status: j['status'] as String,
      passengerName: j['passengerName'] as String,
    );
  }
}
