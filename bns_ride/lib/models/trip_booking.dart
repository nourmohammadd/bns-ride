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
  // Google Maps (added): where to pick up / drop off this passenger, null for older requests
  final double? pickupLatitude;
  final double? pickupLongitude;
  final String? pickupLabel;
  final double? dropoffLatitude;
  final double? dropoffLongitude;
  final String? dropoffLabel;

  bool get hasPickupPoint => pickupLatitude != null && pickupLongitude != null;
  bool get hasDropoffPoint => dropoffLatitude != null && dropoffLongitude != null;

  const TripBooking({
    required this.id, this.meeting,
    required this.status,
    required this.passengerName,
    this.attendance,
    this.passengerId,
    this.passengerRating,
    this.passengerRatingCount = 0,
    this.passengerNoShows = 0,
    this.pickupLatitude,
    this.pickupLongitude,
    this.pickupLabel,
    this.dropoffLatitude,
    this.dropoffLongitude,
    this.dropoffLabel,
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
      pickupLatitude: (j['pickupLatitude'] as num?)?.toDouble(),
      pickupLongitude: (j['pickupLongitude'] as num?)?.toDouble(),
      pickupLabel: j['pickupLabel'] as String?,
      dropoffLatitude: (j['dropoffLatitude'] as num?)?.toDouble(),
      dropoffLongitude: (j['dropoffLongitude'] as num?)?.toDouble(),
      dropoffLabel: j['dropoffLabel'] as String?,
    );
  }
}

