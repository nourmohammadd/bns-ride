class Trip {
  final int id;
  final String fromLocation;
  final String toLocation;
  final DateTime departureTime;
  final int totalSeats;
  final int availableSeats;
  final bool femaleOnly;
  final String status;
  final String driverName;
  final int? universityId;
  final String? universityName;
  final String direction;
  final int? driverId;
  final double? driverRating;
  final int driverRatingCount;
  // Google Maps (added). Older trips: SCHEDULED, no coordinates.
  final String rideType;
  final bool hasCoordinates;
  final int? routeDistanceMeters;
  final int? routeDurationSeconds;

  const Trip({
    required this.id,
    required this.fromLocation,
    required this.toLocation,
    required this.departureTime,
    required this.totalSeats,
    required this.availableSeats,
    required this.femaleOnly,
    required this.status,
    required this.driverName,
    this.universityId,
    this.universityName,
    this.direction = 'TO_UNIVERSITY',
    this.driverId,
    this.driverRating,
    this.driverRatingCount = 0,
    this.rideType = 'SCHEDULED',
    this.hasCoordinates = false,
    this.routeDistanceMeters,
    this.routeDurationSeconds,
  });

  bool get isToUniversity => direction == 'TO_UNIVERSITY';

  bool get isInstant => rideType == 'INSTANT';

  /// Live location is shared while the trip is in progress, or while an instant ride is open.
  bool get isTrackable =>
      status == 'IN_PROGRESS' ||
      (isInstant && (status == 'OPEN' || status == 'FULL'));

  factory Trip.fromJson(Map<String, dynamic> j) {
    return Trip(
      id: (j['id'] as num).toInt(),
      fromLocation: j['fromLocation'] as String,
      toLocation: j['toLocation'] as String,
      departureTime: DateTime.parse(j['departureTime'] as String),
      totalSeats: (j['totalSeats'] as num).toInt(),
      availableSeats: (j['availableSeats'] as num).toInt(),
      femaleOnly: j['femaleOnly'] as bool,
      status: j['status'] as String,
      driverName: j['driverName'] as String,
      universityId: (j['universityId'] as num?)?.toInt(),
      universityName: j['universityName'] as String?,
      direction: (j['direction'] as String?) ?? 'TO_UNIVERSITY',
      driverId: (j['driverId'] as num?)?.toInt(),
      driverRating: (j['driverRating'] as num?)?.toDouble(),
      driverRatingCount: (j['driverRatingCount'] as num?)?.toInt() ?? 0,
      rideType: (j['rideType'] as String?) ?? 'SCHEDULED',
      hasCoordinates: j['hasCoordinates'] == true,
      routeDistanceMeters: (j['routeDistanceMeters'] as num?)?.toInt(),
      routeDurationSeconds: (j['routeDurationSeconds'] as num?)?.toInt(),
    );
  }
}
