import 'package:flutter/material.dart';
import 'package:google_maps_flutter/google_maps_flutter.dart';
import '../../core/theme/app_colors.dart';
import '../../core/theme/app_text.dart';
import '../../core/utils/format.dart';
import '../../core/utils/geo.dart';
import '../../core/widgets/app_card.dart';
import '../../core/widgets/map_card.dart';
import '../../core/widgets/status_chip.dart';
import '../../models/maps_models.dart';
import '../../models/trip.dart';
import '../../models/trip_booking.dart';
import '../../services/api_service.dart';
import '../../services/location_service.dart';
import '../../services/location_share_service.dart';
import 'matching_sheet.dart';

/// Driver's map inside the existing trip screen (added for Google Maps): the road route,
/// passenger pickups, the optimized pickup order, live location sharing and smart matching.
class TripMapPanel extends StatefulWidget {
  final Trip trip;
  final List<TripBooking> requests;
  final Future<void> Function() onChanged;

  const TripMapPanel({
    super.key,
    required this.trip,
    required this.requests,
    required this.onChanged,
  });

  @override
  State<TripMapPanel> createState() => _TripMapPanelState();
}

class _TripMapPanelState extends State<TripMapPanel> {
  final _share = LocationShareService.instance;
  TripRouteInfo? _route;
  bool _loading = false;
  String? _error;
  String _loadedKey = '';
  bool _myLocationAllowed = false;

  Trip get _trip => widget.trip;

  bool get _active =>
      _trip.status == 'OPEN' || _trip.status == 'FULL' || _trip.status == 'IN_PROGRESS';

  int get _pending => widget.requests.where((b) => b.status == 'PENDING').length;

  String get _key =>
      '${_trip.status}|${widget.requests.map((b) => '${b.id}:${b.status}:${b.attendance}').join(',')}';

  @override
  void initState() {
    super.initState();
    _share.addListener(_onShareChanged);
    LocationService.hasPermission().then((ok) {
      if (mounted) setState(() => _myLocationAllowed = ok);
    });
    _scheduleLoad();
  }

  @override
  void didUpdateWidget(covariant TripMapPanel oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (_key != _loadedKey) _scheduleLoad();
  }

  void _scheduleLoad() {
    _loadedKey = _key;
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted) _load();
    });
  }

  @override
  void dispose() {
    _share.removeListener(_onShareChanged);
    super.dispose();
  }

  void _onShareChanged() {
    if (mounted) setState(() {});
  }

  Future<void> _load() async {
    if (!_trip.hasCoordinates) return;
    _loadedKey = _key;
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      final r = await ApiService.tripRoute(_trip.id);
      if (mounted) setState(() => _route = r);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } catch (_) {
      if (mounted) setState(() => _error = 'Could not load the route');
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  Future<void> _toggleShare(bool on) async {
    if (on) {
      final problem = await _share.start(_trip.id);
      if (problem != null && mounted) LocationService.showProblem(context, problem);
      if (problem == null && mounted) setState(() => _myLocationAllowed = true);
    } else {
      await _share.stop();
    }
  }

  Future<void> _openMatching() async {
    final changed = await showMatchingSheet(context, _trip);
    if (changed == true) await widget.onChanged();
  }

  Set<Marker> _markers() {
    final markers = <Marker>{};
    final r = _route;
    final origin = r?.origin;
    final destination = r?.destination;
    if (origin != null) {
      markers.add(mapMarker('origin', LatLng(origin.latitude, origin.longitude),
          'Start: ${_trip.fromLocation}', BitmapDescriptor.hueAzure));
    }
    if (destination != null) {
      markers.add(mapMarker('destination', LatLng(destination.latitude, destination.longitude),
          'Destination: ${_trip.toLocation}', BitmapDescriptor.hueRed));
    }
    final start = r?.start;
    if (r != null && r.startIsLive && start != null) {
      markers.add(mapMarker('me', LatLng(start.latitude, start.longitude), 'You (live)',
          BitmapDescriptor.hueViolet));
    }
    for (final s in r?.plan?.stops ?? const <RouteStopInfo>[]) {
      final p = s.place;
      if (p == null) continue;
      markers.add(mapMarker(
        'stop-${s.order}',
        LatLng(p.latitude, p.longitude),
        '${s.order}. ${s.label}',
        BitmapDescriptor.hueGreen,
        snippet: s.eta == null ? null : 'ETA ${two(s.eta!.hour)}:${two(s.eta!.minute)}',
      ));
    }
    for (final b in widget.requests.where((b) => b.status == 'PENDING')) {
      if (b.hasPickupPoint) {
        markers.add(mapMarker('req-p-${b.id}', LatLng(b.pickupLatitude!, b.pickupLongitude!),
            'Request: ${b.passengerName}', BitmapDescriptor.hueOrange,
            snippet: b.pickupLabel ?? 'Pickup'));
      } else if (b.hasDropoffPoint) {
        markers.add(mapMarker('req-d-${b.id}', LatLng(b.dropoffLatitude!, b.dropoffLongitude!),
            'Request: ${b.passengerName}', BitmapDescriptor.hueOrange,
            snippet: b.dropoffLabel ?? 'Drop-off'));
      }
    }
    return markers;
  }

  Widget _shareRow() {
    final sharing = _share.isSharing(_trip.id);
    final error = sharing || _share.tripId == null ? _share.error : null;
    return Container(
      margin: const EdgeInsets.only(top: 12),
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 6),
      decoration: BoxDecoration(
        color: sharing ? AppColors.successBg : AppColors.field,
        borderRadius: BorderRadius.circular(12),
      ),
      child: Row(
        children: [
          Icon(
            sharing ? Icons.share_location_rounded : Icons.location_off_outlined,
            color: sharing ? AppColors.green : AppColors.textMuted,
          ),
          const SizedBox(width: 10),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  sharing ? 'Sharing live location' : 'Live location is off',
                  style: const TextStyle(fontWeight: FontWeight.w700, color: AppColors.textDark),
                ),
                Text(
                  error ??
                      (sharing
                          ? 'Accepted passengers can see you on the map'
                          : 'Turn on so passengers can follow you'),
                  style: AppText.caption,
                ),
              ],
            ),
          ),
          Switch(value: sharing, onChanged: _toggleShare),
        ],
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    if (!_trip.hasCoordinates) {
      return AppCard(
        child: Row(
          children: [
            const Icon(Icons.map_outlined, color: AppColors.textMuted),
            const SizedBox(width: 10),
            const Expanded(
              child: Text(
                'This trip has no map location, so smart matching and live tracking are not available for it.',
                style: AppText.caption,
              ),
            ),
            if (_trip.isTrackable) ...[
              const SizedBox(width: 8),
              Switch(
                value: _share.isSharing(_trip.id),
                onChanged: _toggleShare,
              ),
            ],
          ],
        ),
      );
    }

    final r = _route;
    final plan = r?.plan;
    final stops = plan?.stops ?? const <RouteStopInfo>[];
    return AppCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              const Expanded(child: Text('Route & pickups', style: AppText.cardTitle)),
              if (_loading)
                const SizedBox(
                  width: 16,
                  height: 16,
                  child: CircularProgressIndicator(strokeWidth: 2),
                )
              else
                IconButton(
                  tooltip: 'Refresh',
                  icon: const Icon(Icons.refresh_rounded),
                  onPressed: _load,
                ),
            ],
          ),
          const SizedBox(height: 8),
          MapCard(
            markers: _markers(),
            route: decodePolyline(plan?.polyline),
            height: 230,
            showMyLocation: _myLocationAllowed,
          ),
          const SizedBox(height: 10),
          if (_error != null)
            Text(_error!, style: const TextStyle(color: AppColors.error, fontSize: 12.5))
          else if (plan != null)
            Wrap(
              spacing: 8,
              runSpacing: 8,
              children: [
                StatusChip(
                  label: '${formatDistance(plan.distanceMeters)} · ${formatDuration(plan.durationSeconds)}',
                  icon: Icons.route_outlined,
                  kind: ChipKind.info,
                ),
                if (plan.arrivalAtDestination != null)
                  StatusChip(
                    label: 'Arrive ${two(plan.arrivalAtDestination!.hour)}:${two(plan.arrivalAtDestination!.minute)}',
                    icon: Icons.flag_outlined,
                  ),
                if (plan.twoOptImprovementSeconds > 0)
                  StatusChip(
                    label: '2-opt saved ${formatDuration(plan.twoOptImprovementSeconds)}',
                    kind: ChipKind.success,
                  ),
                if (r?.estimated == true)
                  const StatusChip(label: 'Approximate', kind: ChipKind.warning),
              ],
            ),
          if (stops.isNotEmpty) ...[
            const SizedBox(height: 12),
            const Text('PICKUP ORDER', style: AppText.fieldLabel),
            const SizedBox(height: 6),
            for (final s in stops)
              Padding(
                padding: const EdgeInsets.symmetric(vertical: 3),
                child: Row(
                  children: [
                    CircleAvatar(
                      radius: 11,
                      backgroundColor: s.isPickup ? AppColors.successBg : AppColors.primarySoft,
                      child: Text(
                        '${s.order}',
                        style: const TextStyle(fontSize: 11, fontWeight: FontWeight.w800),
                      ),
                    ),
                    const SizedBox(width: 8),
                    Expanded(child: Text(s.label, style: AppText.body)),
                    if (s.eta != null)
                      Text('${two(s.eta!.hour)}:${two(s.eta!.minute)}', style: AppText.caption),
                  ],
                ),
              ),
          ],
          if (_trip.isTrackable) _shareRow(),
          if ((_trip.status == 'OPEN' || _trip.status == 'FULL') && _pending > 0) ...[
            const SizedBox(height: 12),
            SizedBox(
              width: double.infinity,
              child: OutlinedButton.icon(
                onPressed: _openMatching,
                icon: const Icon(Icons.auto_awesome_outlined),
                label: Text('Smart matching ($_pending request${_pending == 1 ? '' : 's'})'),
              ),
            ),
          ],
          if (!_active && r?.message != null) ...[
            const SizedBox(height: 8),
            Text(r!.message!, style: AppText.caption),
          ],
        ],
      ),
    );
  }
}
