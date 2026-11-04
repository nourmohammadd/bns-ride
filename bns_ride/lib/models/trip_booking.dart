class TripBooking {
  final int id;
  final String? meeting;
  final String status;
  final String passengerName;
  final String? attendance;
  final int? passengerId;
  final double? passengerRating;
  final int passengerRatingCount;
  final int passengerNoShows;

  const TripBooking({
    required this.id, this.meeting,
    required this.status,
    required this.passengerName,
    this.attendance,
    this.passengerId,
    this.passengerRating,
    this.passengerRatingCount = 0,
    this.passengerNoShows = 0,
  });

  factory TripBooking.fromJson(Map<String, dynamic> j) {
    return TripBooking(
      meeting: j['meeting'] as String?,
      id: (j['id'] as num).toInt(),
      status: j['status'] as String,
      passengerName: j['passengerName'] as String,
      attendance: j['attendance'] as String?,
      passengerId: (j['passengerId'] as num?)?.toInt(),
      passengerRating: (j['passengerRating'] as num?)?.toDouble(),
      passengerRatingCount: (j['passengerRatingCount'] as num?)?.toInt() ?? 0,
      passengerNoShows: (j['passengerNoShows'] as num?)?.toInt() ?? 0,
    );
  }
}

