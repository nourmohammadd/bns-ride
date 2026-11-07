import 'dart:async';
import 'package:flutter/foundation.dart';
import 'package:geolocator/geolocator.dart';
import 'api_service.dart';
import 'location_service.dart';

/// Shares the driver's GPS position with the backend during an active trip (added).
///
/// One trip at a time. Positions come from the GPS stream and are sent at most every
/// few seconds. Sharing stops by itself when the backend says the trip is no longer
/// trackable (completed, cancelled or expired), and the driver can stop it at any time.
/// On Android a foreground notification keeps it running while the app is in the background.
class LocationShareService extends ChangeNotifier {
  LocationShareService._();

  static final LocationShareService instance = LocationShareService._();

  int? _tripId;
  StreamSubscription<Position>? _subscription;
  Timer? _timer;
  Position? _last;
  DateTime? _lastSentAt;
  bool _sending = false;
  int _intervalSeconds = 5;
  String? _error;

  int? get tripId => _tripId;
  bool get active => _tripId != null;
  String? get error => _error;
  DateTime? get lastSentAt => _lastSentAt;

  bool isSharing(int tripId) => _tripId == tripId;

  LocationSettings _settings() {
    if (!kIsWeb && defaultTargetPlatform == TargetPlatform.android) {
      return AndroidSettings(
        accuracy: LocationAccuracy.high,
        distanceFilter: 10,
        intervalDuration: const Duration(seconds: 5),
        foregroundNotificationConfig: const ForegroundNotificationConfig(
          notificationTitle: 'BNS Ride',
          notificationText: 'Sharing your live location with your passengers',
          enableWakeLock: true,
        ),
      );
    }
    return LocationSettings(accuracy: LocationAccuracy.high, distanceFilter: 10);
  }

  /// Starts sharing for [tripId]. Returns a problem when location cannot be used.
  Future<LocationProblem?> start(int tripId) async {
    if (_tripId == tripId && _subscription != null) return null;
    await stop(notifyServer: false);

    final problem = await LocationService.ensurePermission();
    if (problem != null) {
      _error = LocationService.message(problem);
      notifyListeners();
      return problem;
    }

    _tripId = tripId;
    _error = null;
    _lastSentAt = null;
    try {
      _subscription = Geolocator.getPositionStream(locationSettings: _settings()).listen(
        (p) {
          _last = p;
          _send();
        },
        onError: (Object e) {
          _error = 'Location updates paused. Check that GPS is on.';
          notifyListeners();
        },
      );
    } catch (_) {
      _error = 'Could not start location updates';
    }
    // keeps "updated N s ago" fresh for passengers even while the car is standing still
    _timer = Timer.periodic(const Duration(seconds: 1), (_) => _send());

    // send a first position right away
    LocationService.current().then((r) {
      if (r.position != null && _tripId == tripId) {
        _last = r.position;
        _send();
      }
    });
    notifyListeners();
    return null;
  }

  /// Stops sharing. With [notifyServer] the backend erases the last position at once.
  Future<void> stop({bool notifyServer = true}) async {
    final id = _tripId;
    _tripId = null;
    _timer?.cancel();
    _timer = null;
    await _subscription?.cancel();
    _subscription = null;
    _last = null;
    if (notifyServer && id != null) {
      try {
        await ApiService.stopLocation(id);
      } catch (_) {}
    }
    notifyListeners();
  }

  Future<void> _send() async {
    final id = _tripId;
    final p = _last;
    if (id == null || p == null || _sending) return;
    final now = DateTime.now();
    final sent = _lastSentAt;
    if (sent != null &&
        now.difference(sent).inMilliseconds < _intervalSeconds * 1000 - 300) {
      return;
    }
    _sending = true;
    try {
      final ack = await ApiService.sendLocation(
        id,
        latitude: p.latitude,
        longitude: p.longitude,
        accuracy: p.accuracy >= 0 ? p.accuracy : null,
        heading: p.heading >= 0 ? p.heading : null,
        speed: p.speed >= 0 ? p.speed : null,
      );
      final next = (ack['nextUpdateSeconds'] as num?)?.toInt();
      if (next != null && next > 0) _intervalSeconds = next;
      _lastSentAt = now;
      if (_error != null) {
        _error = null;
        notifyListeners();
      }
    } on ApiException catch (e) {
      if (e.statusCode == 409 || e.statusCode == 403 || e.statusCode == 404) {
        // the trip ended or is not trackable: stop for good
        await stop(notifyServer: false);
      }
      _error = e.message;
      notifyListeners();
    } catch (_) {
      _error = 'Could not send your location. Retrying…';
      notifyListeners();
    } finally {
      _sending = false;
    }
  }
}
