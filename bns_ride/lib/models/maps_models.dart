import 'trip.dart';

// Response models of the Google Maps endpoints (added). Parsing is lenient so that
// missing fields (old trips without coordinates) never throw.

double? _d(dynamic v) => (v as num?)?.toDouble();
int? _i(dynamic v) => (v as num?)?.toInt();
DateTime? _t(dynamic v) => v == null ? null : DateTime.tryParse(v.toString());
List<String> _strings(dynamic v) =>
    ((v as List?) ?? const []).map((e) => e.toString()).toList();

class MapPlace {
  final double latitude;
  final double longitude;
  final String? label;

  const MapPlace({required this.latitude, required this.longitude, this.label});

  static MapPlace? fromJson(dynamic j) {
    if (j is! Map<String, dynamic>) return null;
    final lat = _d(j['latitude']);
    final lng = _d(j['longitude']);
    if (lat == null || lng == null) return null;
    return MapPlace(latitude: lat, longitude: lng, label: j['label'] as String?);
  }
}

class RouteInfo {
  final String? polyline;
  final int distanceMeters;
  final int durationSeconds;
  final bool estimated;

  const RouteInfo({
    this.polyline,
    required this.distanceMeters,
    required this.durationSeconds,
    required this.estimated,
  });

  factory RouteInfo.fromJson(Map<String, dynamic> j) => RouteInfo(
    polyline: j['polyline'] as String?,
    distanceMeters: _i(j['distanceMeters']) ?? 0,
    durationSeconds: _i(j['durationSeconds']) ?? 0,
    estimated: j['estimated'] == true,
  );
}

class MatchInfo {
  final bool suitable;
  final double score;
  final List<String> reasons;
  final int? detourSeconds;
  final int? detourMeters;
  final int? driverToPickupSeconds;
  final int? driverToPickupMeters;
  final DateTime? estimatedPickupTime;
  final DateTime? estimatedDropoffTime;
  final double? routeOffsetMeters;
  final bool estimated;

  const MatchInfo({
    required this.suitable,
    required this.score,
    required this.reasons,
    this.detourSeconds,
    this.detourMeters,
    this.driverToPickupSeconds,
    this.driverToPickupMeters,
    this.estimatedPickupTime,
    this.estimatedDropoffTime,
    this.routeOffsetMeters,
    this.estimated = false,
  });

  factory MatchInfo.fromJson(Map<String, dynamic> j) => MatchInfo(
    suitable: j['suitable'] == true,
    score: _d(j['score']) ?? 0,
    reasons: _strings(j['reasons']),
    detourSeconds: _i(j['detourSeconds']),
    detourMeters: _i(j['detourMeters']),
    driverToPickupSeconds: _i(j['driverToPickupSeconds']),
    driverToPickupMeters: _i(j['driverToPickupMeters']),
    estimatedPickupTime: _t(j['estimatedPickupTime']),
    estimatedDropoffTime: _t(j['estimatedDropoffTime']),
    routeOffsetMeters: _d(j['routeOffsetMeters']),
    estimated: j['estimated'] == true,
  );
}

/// The driver's car, from the approved vehicle licence (plate only after the booking is accepted).
class VehicleInfo {
  final String? make;
  final String? model;
  final int? year;
  final String? color;
  final int? seats;
  final String? plateNumber;

  const VehicleInfo({this.make, this.model, this.year, this.color, this.seats, this.plateNumber});

  static VehicleInfo? fromJson(dynamic j) {
    if (j is! Map<String, dynamic>) return null;
    return VehicleInfo(
      make: j['make'] as String?,
      model: j['model'] as String?,
      year: _i(j['year']),
      color: j['color'] as String?,
      seats: _i(j['seats']),
      plateNumber: j['plateNumber'] as String?,
    );
  }

  /// "Toyota Corolla · 2021"
  String get title {
    final name = [make, model].where((s) => s != null && s.trim().isNotEmpty).join(' ');
    if (name.isEmpty) return year == null ? 'Vehicle' : 'Vehicle · $year';
    return year == null ? name : '$name · $year';
  }

  /// "Toyota Corolla · Red · WB4821"
  String get summary => [
    [make, model].where((s) => s != null && s.trim().isNotEmpty).join(' '),
    if (color != null && color!.trim().isNotEmpty) color!,
    if (plateNumber != null && plateNumber!.trim().isNotEmpty) plateNumber!,
  ].where((s) => s.isNotEmpty).join(' · ');
}

/// Driver details shown on instant (and scheduled) search results.
class DriverCard {
  final String? gender;
  final bool verified;
  final VehicleInfo? vehicle;
  final MapPlace? approximatePosition;

  const DriverCard({this.gender, required this.verified, this.vehicle, this.approximatePosition});

  bool get isFemale => gender == 'FEMALE';

  static DriverCard? fromJson(dynamic j) {
    if (j is! Map<String, dynamic>) return null;
    return DriverCard(
      gender: j['gender'] as String?,
      verified: j['verified'] == true,
      vehicle: VehicleInfo.fromJson(j['vehicle']),
      approximatePosition: MapPlace.fromJson(j['approximatePosition']),
    );
  }
}

class RideOption {
  final Trip trip;
  final MatchInfo? match;
  final DriverCard? driver; // added for Instant Booking

  const RideOption({required this.trip, this.match, this.driver});

  factory RideOption.fromJson(Map<String, dynamic> j) => RideOption(
    trip: Trip.fromJson(j['trip'] as Map<String, dynamic>),
    match: j['match'] is Map<String, dynamic>
        ? MatchInfo.fromJson(j['match'] as Map<String, dynamic>)
        : null,
    driver: DriverCard.fromJson(j['driver']),
  );
}

class RideSearchResult {
  final bool estimated;
  final String? note;
  final List<RideOption> suitable;
  final List<RideOption> notSuitable;
  final List<Trip> withoutLocation;

  const RideSearchResult({
    required this.estimated,
    this.note,
    required this.suitable,
    required this.notSuitable,
    required this.withoutLocation,
  });

  factory RideSearchResult.fromJson(Map<String, dynamic> j) => RideSearchResult(
    estimated: j['estimated'] == true,
    note: j['note'] as String?,
    suitable: ((j['suitable'] as List?) ?? const [])
        .map((e) => RideOption.fromJson(e as Map<String, dynamic>))
        .toList(),
    notSuitable: ((j['notSuitable'] as List?) ?? const [])
        .map((e) => RideOption.fromJson(e as Map<String, dynamic>))
        .toList(),
    withoutLocation: ((j['withoutLocation'] as List?) ?? const [])
        .map((e) => Trip.fromJson(e as Map<String, dynamic>))
        .toList(),
  );
}

class RouteStopInfo {
  final int order;
  final int? bookingId;
  final String kind;
  final String label;
  final MapPlace? place;
  final DateTime? eta;

  const RouteStopInfo({
    required this.order,
    this.bookingId,
    required this.kind,
    required this.label,
    this.place,
    this.eta,
  });

  bool get isPickup => kind == 'PICKUP';

  factory RouteStopInfo.fromJson(Map<String, dynamic> j) => RouteStopInfo(
    order: _i(j['order']) ?? 0,
    bookingId: _i(j['bookingId']),
    kind: (j['kind'] as String?) ?? 'PICKUP',
    label: (j['label'] as String?) ?? '',
    place: MapPlace.fromJson(j['place']),
    eta: _t(j['eta']),
  );
}

class PlanInfo {
  final List<RouteStopInfo> stops;
  final String? polyline;
  final int distanceMeters;
  final int durationSeconds;
  final DateTime? arrivalAtDestination;
  final int greedyDurationSeconds;
  final int finalDurationSeconds;
  final int twoOptImprovementSeconds;
  final bool feasible;
  final String? problem;

  const PlanInfo({
    required this.stops,
    this.polyline,
    required this.distanceMeters,
    required this.durationSeconds,
    this.arrivalAtDestination,
    required this.greedyDurationSeconds,
    required this.finalDurationSeconds,
    required this.twoOptImprovementSeconds,
    required this.feasible,
    this.problem,
  });

  static PlanInfo? fromJson(dynamic j) {
    if (j is! Map<String, dynamic>) return null;
    return PlanInfo(
      stops: ((j['stops'] as List?) ?? const [])
          .map((e) => RouteStopInfo.fromJson(e as Map<String, dynamic>))
          .toList(),
      polyline: j['polyline'] as String?,
      distanceMeters: _i(j['distanceMeters']) ?? 0,
      durationSeconds: _i(j['durationSeconds']) ?? 0,
      arrivalAtDestination: _t(j['arrivalAtDestination']),
      greedyDurationSeconds: _i(j['greedyDurationSeconds']) ?? 0,
      finalDurationSeconds: _i(j['finalDurationSeconds']) ?? 0,
      twoOptImprovementSeconds: _i(j['twoOptImprovementSeconds']) ?? 0,
      feasible: j['feasible'] != false,
      problem: j['problem'] as String?,
    );
  }
}

class TripRouteInfo {
  final bool estimated;
  final MapPlace? start;
  final bool startIsLive;
  final MapPlace? origin;
  final MapPlace? destination;
  final PlanInfo? plan;
  final String? message;

  const TripRouteInfo({
    required this.estimated,
    this.start,
    required this.startIsLive,
    this.origin,
    this.destination,
    this.plan,
    this.message,
  });

  factory TripRouteInfo.fromJson(Map<String, dynamic> j) => TripRouteInfo(
    estimated: j['estimated'] == true,
    start: MapPlace.fromJson(j['start']),
    startIsLive: j['startIsLive'] == true,
    origin: MapPlace.fromJson(j['origin']),
    destination: MapPlace.fromJson(j['destination']),
    plan: PlanInfo.fromJson(j['plan']),
    message: j['message'] as String?,
  );
}

class SuggestedRequest {
  final int bookingId;
  final String passengerName;
  final int round;
  final double score;
  final int addedSeconds;
  final int addedMeters;
  final DateTime? estimatedPickupTime;
  final String explanation;
  final MapPlace? pickup;
  final MapPlace? dropoff;

  const SuggestedRequest({
    required this.bookingId,
    required this.passengerName,
    required this.round,
    required this.score,
    required this.addedSeconds,
    required this.addedMeters,
    this.estimatedPickupTime,
    required this.explanation,
    this.pickup,
    this.dropoff,
  });

  factory SuggestedRequest.fromJson(Map<String, dynamic> j) => SuggestedRequest(
    bookingId: _i(j['bookingId']) ?? 0,
    passengerName: (j['passengerName'] as String?) ?? '',
    round: _i(j['round']) ?? 0,
    score: _d(j['score']) ?? 0,
    addedSeconds: _i(j['addedSeconds']) ?? 0,
    addedMeters: _i(j['addedMeters']) ?? 0,
    estimatedPickupTime: _t(j['estimatedPickupTime']),
    explanation: (j['explanation'] as String?) ?? '',
    pickup: MapPlace.fromJson(j['pickup']),
    dropoff: MapPlace.fromJson(j['dropoff']),
  );
}

class NotSuggestedRequest {
  final int bookingId;
  final String passengerName;
  final List<String> reasons;

  const NotSuggestedRequest({
    required this.bookingId,
    required this.passengerName,
    required this.reasons,
  });

  factory NotSuggestedRequest.fromJson(Map<String, dynamic> j) =>
      NotSuggestedRequest(
        bookingId: _i(j['bookingId']) ?? 0,
        passengerName: (j['passengerName'] as String?) ?? '',
        reasons: _strings(j['reasons']),
      );
}

class MatchingInfo {
  final bool available;
  final String? message;
  final bool estimated;
  final int seatsAvailable;
  final int seatsLeftIfAccepted;
  final int directDurationSeconds;
  final List<SuggestedRequest> suggested;
  final List<NotSuggestedRequest> notSuggested;
  final PlanInfo? currentRoute;
  final PlanInfo? proposedRoute;

  const MatchingInfo({
    required this.available,
    this.message,
    required this.estimated,
    required this.seatsAvailable,
    required this.seatsLeftIfAccepted,
    required this.directDurationSeconds,
    required this.suggested,
    required this.notSuggested,
    this.currentRoute,
    this.proposedRoute,
  });

  factory MatchingInfo.fromJson(Map<String, dynamic> j) => MatchingInfo(
    available: j['available'] == true,
    message: j['message'] as String?,
    estimated: j['estimated'] == true,
    seatsAvailable: _i(j['seatsAvailable']) ?? 0,
    seatsLeftIfAccepted: _i(j['seatsLeftIfAccepted']) ?? 0,
    directDurationSeconds: _i(j['directDurationSeconds']) ?? 0,
    suggested: ((j['suggested'] as List?) ?? const [])
        .map((e) => SuggestedRequest.fromJson(e as Map<String, dynamic>))
        .toList(),
    notSuggested: ((j['notSuggested'] as List?) ?? const [])
        .map((e) => NotSuggestedRequest.fromJson(e as Map<String, dynamic>))
        .toList(),
    currentRoute: PlanInfo.fromJson(j['currentRoute']),
    proposedRoute: PlanInfo.fromJson(j['proposedRoute']),
  );
}

class DriverPosition {
  final double latitude;
  final double longitude;
  final double? heading;
  final int ageSeconds;
  final bool stale;

  const DriverPosition({
    required this.latitude,
    required this.longitude,
    this.heading,
    required this.ageSeconds,
    required this.stale,
  });

  static DriverPosition? fromJson(dynamic j) {
    if (j is! Map<String, dynamic>) return null;
    final lat = _d(j['latitude']);
    final lng = _d(j['longitude']);
    if (lat == null || lng == null) return null;
    return DriverPosition(
      latitude: lat,
      longitude: lng,
      heading: _d(j['headingDegrees']),
      ageSeconds: _i(j['ageSeconds']) ?? 0,
      stale: j['stale'] == true,
    );
  }
}

class TrackingInfo {
  final String tripStatus;
  final bool active;
  final bool sharing;
  final String? message;
  final DriverPosition? driver;
  final MapPlace? origin;
  final MapPlace? destination;
  final MapPlace? myPickup;
  final MapPlace? myDropoff;
  final bool pickedUp;
  final String? polyline;
  final int? etaToMyPickupSeconds;
  final int? distanceToMyPickupMeters;
  final int? etaToDestinationSeconds;
  final DateTime? etaToDestinationAt;
  final int? stopsBeforeMine;
  final String? nextStop;
  final List<RouteStopInfo> stops;
  final bool estimated;
  final int pollSeconds;
  final VehicleInfo? vehicle; // the driver's car, to recognise it at pickup

  const TrackingInfo({
    required this.tripStatus,
    required this.active,
    required this.sharing,
    this.message,
    this.driver,
    this.origin,
    this.destination,
    this.myPickup,
    this.myDropoff,
    required this.pickedUp,
    this.polyline,
    this.etaToMyPickupSeconds,
    this.distanceToMyPickupMeters,
    this.etaToDestinationSeconds,
    this.etaToDestinationAt,
    this.stopsBeforeMine,
    this.nextStop,
    required this.stops,
    required this.estimated,
    required this.pollSeconds,
    this.vehicle,
  });

  factory TrackingInfo.fromJson(Map<String, dynamic> j) => TrackingInfo(
    tripStatus: (j['tripStatus'] as String?) ?? '',
    active: j['active'] == true,
    sharing: j['sharing'] == true,
    message: j['message'] as String?,
    driver: DriverPosition.fromJson(j['driver']),
    origin: MapPlace.fromJson(j['origin']),
    destination: MapPlace.fromJson(j['destination']),
    myPickup: MapPlace.fromJson(j['myPickup']),
    myDropoff: MapPlace.fromJson(j['myDropoff']),
    pickedUp: j['pickedUp'] == true,
    polyline: j['polyline'] as String?,
    etaToMyPickupSeconds: _i(j['etaToMyPickupSeconds']),
    distanceToMyPickupMeters: _i(j['distanceToMyPickupMeters']),
    etaToDestinationSeconds: _i(j['etaToDestinationSeconds']),
    etaToDestinationAt: _t(j['etaToDestinationAt']),
    stopsBeforeMine: _i(j['stopsBeforeMine']),
    nextStop: j['nextStop'] as String?,
    stops: ((j['stops'] as List?) ?? const [])
        .map((e) => RouteStopInfo.fromJson(e as Map<String, dynamic>))
        .toList(),
    estimated: j['estimated'] == true,
    pollSeconds: _i(j['pollSeconds']) ?? 4,
    vehicle: VehicleInfo.fromJson(j['vehicle']),
  );
}
