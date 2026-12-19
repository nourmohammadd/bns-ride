import 'dart:async';
import 'package:flutter/material.dart';
import 'package:geolocator/geolocator.dart';

// Google Maps integration (added): GPS position with clear handling of a disabled GPS,
// a denied or permanently denied permission, and a position that cannot be obtained.

enum LocationProblem { serviceDisabled, denied, deniedForever, unavailable }

class LocationResult {
  final Position? position;
  final LocationProblem? problem;

  const LocationResult.success(Position this.position) : problem = null;
  const LocationResult.failure(LocationProblem this.problem) : position = null;

  bool get ok => position != null;
}

class LocationService {
  LocationService._();

  static String message(LocationProblem problem) => switch (problem) {
    LocationProblem.serviceDisabled =>
      'Location (GPS) is turned off. Turn it on to use your current position.',
    LocationProblem.denied =>
      'Location permission was denied. You can still choose the point on the map.',
    LocationProblem.deniedForever =>
      'Location permission is blocked. Allow it in the app settings.',
    LocationProblem.unavailable =>
      'Your location is not available right now. Try again or choose the point on the map.',
  };

  /// Checks that location is on and asks for permission when needed. Null means everything is fine.
  static Future<LocationProblem?> ensurePermission() async {
    try {
      if (!await Geolocator.isLocationServiceEnabled()) {
        return LocationProblem.serviceDisabled;
      }
      var permission = await Geolocator.checkPermission();
      if (permission == LocationPermission.denied) {
        permission = await Geolocator.requestPermission();
      }
      if (permission == LocationPermission.denied) return LocationProblem.denied;
      if (permission == LocationPermission.deniedForever) {
        return LocationProblem.deniedForever;
      }
      return null;
    } catch (_) {
      return LocationProblem.unavailable;
    }
  }

  /// True when the app may already use location (used to turn on the blue dot on maps).
  static Future<bool> hasPermission() async {
    try {
      final p = await Geolocator.checkPermission();
      return p == LocationPermission.whileInUse || p == LocationPermission.always;
    } catch (_) {
      return false;
    }
  }

  /// The current GPS position, falling back to the last known one if a fresh fix takes too long.
  static Future<LocationResult> current() async {
    final problem = await ensurePermission();
    if (problem != null) return LocationResult.failure(problem);
    try {
      final position = await Geolocator.getCurrentPosition(
        locationSettings: LocationSettings(
          accuracy: LocationAccuracy.high,
          timeLimit: const Duration(seconds: 15),
        ),
      );
      return LocationResult.success(position);
    } on LocationServiceDisabledException {
      return const LocationResult.failure(LocationProblem.serviceDisabled);
    } on PermissionDeniedException {
      return const LocationResult.failure(LocationProblem.denied);
    } catch (_) {
      try {
        final last = await Geolocator.getLastKnownPosition();
        if (last != null) return LocationResult.success(last);
      } catch (_) {}
      return const LocationResult.failure(LocationProblem.unavailable);
    }
  }

  /// Opens the screen that fixes the problem (location settings or app settings).
  static Future<void> openSettingsFor(LocationProblem problem) async {
    try {
      if (problem == LocationProblem.serviceDisabled) {
        await Geolocator.openLocationSettings();
      } else if (problem == LocationProblem.deniedForever) {
        await Geolocator.openAppSettings();
      }
    } catch (_) {}
  }

  /// A snackbar explaining the problem, with a Settings button when that helps.
  static void showProblem(BuildContext context, LocationProblem problem) {
    final canFix = problem == LocationProblem.serviceDisabled ||
        problem == LocationProblem.deniedForever;
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(
        content: Text(message(problem)),
        action: canFix
            ? SnackBarAction(
                label: 'Settings',
                onPressed: () => openSettingsFor(problem),
              )
            : null,
      ),
    );
  }
}
