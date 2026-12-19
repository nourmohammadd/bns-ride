import 'dart:async';
import 'package:flutter/material.dart';
import 'package:google_maps_flutter/google_maps_flutter.dart';
import '../../core/theme/app_colors.dart';
import '../../core/theme/app_text.dart';
import '../../core/utils/format.dart';
import '../../core/utils/geo.dart';
import '../../core/widgets/app_card.dart';
import '../../core/widgets/map_card.dart';
import '../../core/widgets/message_banner.dart';
import '../../core/widgets/status_chip.dart';
import '../../models/maps_models.dart';
import '../../services/api_service.dart';

/// Passenger's live view of the driver during an active trip (added for Google Maps).
/// Polls the backend every few seconds; the backend only answers for accepted passengers
/// of an active trip, and stops sharing as soon as the trip ends.
class LiveTrackingScreen extends StatefulWidget {
  final int tripId;
  final String title;

  const LiveTrackingScreen({super.key, required this.tripId, required this.title});

  @override
  State<LiveTrackingScreen> createState() => _LiveTrackingScreenState();
}

class _LiveTrackingScreenState extends State<LiveTrackingScreen> {
  TrackingInfo? _info;
  String? _error;
  Timer? _timer;
  bool _loading = false;
  bool _stopped = false;

  @override
  void initState() {
    super.initState();
    _poll();
  }

  @override
  void dispose() {
    _timer?.cancel();
    super.dispose();
  }

  Future<void> _poll() async {
    if (_loading || _stopped) return;
    _loading = true;
    try {
      final info = await ApiService.tracking(widget.tripId);
      if (!mounted) return;
      setState(() {
        _info = info;
        _error = null;
      });
      if (!info.active) {
        _stopped = true; // trip completed or cancelled: tracking is over
      } else {
        _schedule(info.pollSeconds);
      }
    } on ApiException catch (e) {
      if (!mounted) return;
      setState(() => _error = e.message);
      if (e.statusCode == 403 || e.statusCode == 404 || e.statusCode == 401) {
        _stopped = true;
      } else {
        _schedule(8);
      }
    } catch (_) {
      if (!mounted) return;
      setState(() => _error = 'Connection problem. Retrying…');
      _schedule(8);
    } finally {
      _loading = false;
    }
  }

  void _schedule(int seconds) {
    _timer?.cancel();
    _timer = Timer(Duration(seconds: seconds.clamp(2, 30).toInt()), _poll);
  }

  Set<Marker> _markers(TrackingInfo info) {
    final markers = <Marker>{};
    final driver = info.driver;
    if (driver != null) {
      markers.add(mapMarker('driver', LatLng(driver.latitude, driver.longitude), 'Driver',
          BitmapDescriptor.hueAzure,
          snippet: driver.stale ? 'Last update ${formatDuration(driver.ageSeconds)} ago' : 'Live'));
    }
    final pickup = info.myPickup;
    if (pickup != null && !info.pickedUp) {
      markers.add(mapMarker('pickup', LatLng(pickup.latitude, pickup.longitude), 'Your pickup',
          BitmapDescriptor.hueGreen, snippet: pickup.label));
    }
    final end = info.myDropoff ?? info.destination;
    if (end != null) {
      markers.add(mapMarker('destination', LatLng(end.latitude, end.longitude),
          info.myDropoff != null ? 'Your drop-off' : 'Destination', BitmapDescriptor.hueRed,
          snippet: end.label));
    }
    return markers;
  }

  Widget _summary(TrackingInfo info) {
    final lines = <Widget>[];
    if (!info.active) {
      lines.add(MessageBanner(message: info.message ?? 'Live tracking has ended', isError: false));
      return Column(children: lines);
    }
    if (info.driver == null) {
      lines.add(MessageBanner(message: info.message ?? 'Waiting for the driver\'s location'));
      return Column(children: lines);
    }

    final String headline;
    if (!info.pickedUp && info.etaToMyPickupSeconds != null) {
      headline = 'Driver arrives in ${formatDuration(info.etaToMyPickupSeconds)}';
    } else if (info.etaToDestinationSeconds != null) {
      headline = 'Arriving in ${formatDuration(info.etaToDestinationSeconds)}';
    } else {
      headline = 'Driver is on the way';
    }
    final at = info.etaToDestinationAt;
    lines.add(Text(headline, style: AppText.heading));
    lines.add(const SizedBox(height: 8));
    lines.add(
      Wrap(
        spacing: 8,
        runSpacing: 8,
        children: [
          if (!info.pickedUp && info.distanceToMyPickupMeters != null)
            StatusChip(label: formatDistance(info.distanceToMyPickupMeters), icon: Icons.route_outlined),
          if (info.stopsBeforeMine != null && info.stopsBeforeMine! > 0)
            StatusChip(
              label: '${info.stopsBeforeMine} stop${info.stopsBeforeMine == 1 ? '' : 's'} before you',
              icon: Icons.people_outline,
            ),
          if (at != null)
            StatusChip(label: 'At destination ${two(at.hour)}:${two(at.minute)}', icon: Icons.flag_outlined),
          if (info.pickedUp) const StatusChip(label: 'Picked up', kind: ChipKind.success),
          StatusChip(
            label: info.driver!.stale
                ? 'Updated ${formatDuration(info.driver!.ageSeconds)} ago'
                : 'Live',
            kind: info.driver!.stale ? ChipKind.warning : ChipKind.success,
            icon: Icons.podcasts_rounded,
          ),
          if (info.estimated) const StatusChip(label: 'Approximate', kind: ChipKind.warning),
        ],
      ),
    );
    if (info.nextStop != null) {
      lines.add(const SizedBox(height: 8));
      lines.add(Text('Next stop: ${info.nextStop}', style: AppText.caption));
    }
    if (info.message != null) {
      lines.add(const SizedBox(height: 4));
      lines.add(Text(info.message!, style: const TextStyle(color: AppColors.warning, fontSize: 12.5)));
    }
    return Column(crossAxisAlignment: CrossAxisAlignment.start, children: lines);
  }

  @override
  Widget build(BuildContext context) {
    final info = _info;
    return Scaffold(
      appBar: AppBar(
        title: const Text('Live tracking', style: TextStyle(fontWeight: FontWeight.w700)),
        actions: [
          IconButton(
            tooltip: 'Refresh',
            icon: const Icon(Icons.refresh_rounded),
            onPressed: () {
              _stopped = false;
              _poll();
            },
          ),
        ],
      ),
      body: ListView(
        padding: const EdgeInsets.all(16),
        children: [
          Text(widget.title, style: AppText.cardTitle),
          const SizedBox(height: 12),
          if (info == null && _error == null)
            const Padding(
              padding: EdgeInsets.symmetric(vertical: 60),
              child: Center(child: CircularProgressIndicator()),
            ),
          if (_error != null) MessageBanner(message: _error!),
          if (info != null) ...[
            MapCard(
              markers: _markers(info),
              route: info.active ? decodePolyline(info.polyline) : const [],
              height: 360,
            ),
            const SizedBox(height: 14),
            AppCard(child: _summary(info)),
            // added for Instant Booking: the car to look for at the pickup point
            if (info.vehicle != null && info.vehicle!.summary.isNotEmpty) ...[
              const SizedBox(height: 10),
              AppCard(
                child: Row(
                  children: [
                    const Icon(Icons.directions_car_filled_rounded, color: AppColors.primary),
                    const SizedBox(width: 10),
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          const Text('Look for', style: AppText.caption),
                          Text(info.vehicle!.summary, style: AppText.cardTitle),
                        ],
                      ),
                    ),
                    if (info.vehicle!.seats != null)
                      Text('${info.vehicle!.seats} seats', style: AppText.caption),
                  ],
                ),
              ),
            ],
          ],
        ],
      ),
    );
  }
}
