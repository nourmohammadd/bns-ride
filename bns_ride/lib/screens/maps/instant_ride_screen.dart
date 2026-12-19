import 'package:flutter/material.dart';
import 'package:google_maps_flutter/google_maps_flutter.dart';
import '../../core/theme/app_colors.dart';
import '../../core/theme/app_text.dart';
import '../../core/widgets/driver_offer_card.dart';
import '../../core/widgets/location_pick_row.dart';
import '../../core/widgets/map_card.dart';
import '../../core/widgets/message_banner.dart';
import '../../core/widgets/primary_button.dart';
import '../../models/maps_models.dart';
import '../../models/university.dart';
import '../../services/api_service.dart';
import '../../services/location_service.dart';
import 'map_picker_screen.dart';

/// Instant Ride for passengers (added for Google Maps): drivers leaving now near the
/// passenger's GPS position, ranked by the backend with road times from the driver's
/// current location. A request follows the existing accept/reject flow.
class InstantRideScreen extends StatefulWidget {
  const InstantRideScreen({super.key});

  @override
  State<InstantRideScreen> createState() => _InstantRideScreenState();
}

class _InstantRideScreenState extends State<InstantRideScreen> {
  List<University> _universities = [];
  int? _universityId;
  String _direction = 'TO_UNIVERSITY';
  MapPickerResult? _pickup;
  MapPickerResult? _dropoff;
  bool _locating = false;
  bool _searching = false;
  int? _requestingId;
  RideSearchResult? _result;
  String? _error;
  bool _femaleDriversOnly = false; // the presentation's "Filter: female only ride?"

  bool get _fromUni => _direction == 'FROM_UNIVERSITY';

  @override
  void initState() {
    super.initState();
    _init();
  }

  Future<void> _init() async {
    try {
      final list = await ApiService.universities();
      if (mounted) setState(() => _universities = list);
    } catch (_) {}
    await _locate();
  }

  Future<void> _locate() async {
    setState(() => _locating = true);
    final r = await LocationService.current();
    if (!mounted) return;
    setState(() => _locating = false);
    final p = r.position;
    if (p == null) {
      setState(() => _error = LocationService.message(r.problem ?? LocationProblem.unavailable));
      if (r.problem != null) LocationService.showProblem(context, r.problem!);
      return;
    }
    setState(() {
      _pickup = MapPickerResult(LatLng(p.latitude, p.longitude), label: 'My current location');
      _error = null;
    });
    if (!_fromUni || _dropoff != null) await _search();
  }

  Future<void> _pick({required bool pickup}) async {
    final current = pickup ? _pickup : _dropoff;
    final result = await Navigator.push<MapPickerResult>(
      context,
      MaterialPageRoute(
        builder: (_) => MapPickerScreen(
          title: pickup ? 'Pickup point' : 'Where are you going?',
          initial: current?.point ?? _pickup?.point,
          initialLabel: current?.label,
        ),
      ),
    );
    if (result == null || !mounted) return;
    setState(() {
      if (pickup) {
        _pickup = result;
      } else {
        _dropoff = result;
      }
    });
    await _search();
  }

  Future<void> _search() async {
    final pickup = _pickup;
    if (pickup == null) {
      setState(() => _error = 'Choose your pickup point first');
      return;
    }
    if (_fromUni && _dropoff == null) {
      setState(() => _error = 'Choose where you are going on the map');
      return;
    }
    setState(() {
      _searching = true;
      _error = null;
    });
    try {
      final r = await ApiService.instantRideSearch(
        direction: _direction,
        latitude: pickup.point.latitude,
        longitude: pickup.point.longitude,
        destinationLatitude: _fromUni ? _dropoff?.point.latitude : null,
        destinationLongitude: _fromUni ? _dropoff?.point.longitude : null,
        universityId: _universityId,
      );
      if (mounted) setState(() => _result = r);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } catch (_) {
      if (mounted) setState(() => _error = 'Cannot reach the server. Is it running?');
    } finally {
      if (mounted) setState(() => _searching = false);
    }
  }

  Future<void> _request(RideOption option) async {
    final pickup = _pickup;
    if (pickup == null) return;
    setState(() => _requestingId = option.trip.id);
    try {
      await ApiService.requestInstantRide(
        option.trip.id,
        ApiService.bookingLocation(
          pickupLatitude: pickup.point.latitude,
          pickupLongitude: pickup.point.longitude,
          pickupLabel: pickup.label,
          dropoffLatitude: _fromUni ? _dropoff?.point.latitude : null,
          dropoffLongitude: _fromUni ? _dropoff?.point.longitude : null,
          dropoffLabel: _fromUni ? _dropoff?.label : null,
        ),
      );
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('Request sent. You will be notified when the driver accepts')),
      );
      Navigator.pop(context, true);
    } on ApiException catch (e) {
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(e.message)));
      await _search();
    } catch (_) {
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(content: Text('Cannot reach the server. Is it running?')),
        );
      }
    } finally {
      if (mounted) setState(() => _requestingId = null);
    }
  }

  Set<Marker> _markers() {
    final markers = <Marker>{};
    final p = _pickup;
    if (p != null) {
      markers.add(mapMarker('pickup', p.point, 'Pickup', BitmapDescriptor.hueGreen, snippet: p.label));
    }
    final d = _dropoff;
    if (_fromUni && d != null) {
      markers.add(mapMarker('dropoff', d.point, 'Destination', BitmapDescriptor.hueRed, snippet: d.label));
    }
    // nearby drivers (positions are rounded to about 100 m by the server)
    for (final o in _visibleOptions) {
      final at = o.driver?.approximatePosition;
      if (at == null) continue;
      markers.add(mapMarker(
        'driver-${o.trip.id}',
        LatLng(at.latitude, at.longitude),
        o.trip.driverName,
        BitmapDescriptor.hueAzure,
        snippet: o.driver?.vehicle?.title,
      ));
    }
    if (!_fromUni) {
      for (final u in _universities) {
        if ((_universityId == null || u.id == _universityId) && u.hasLocation) {
          markers.add(mapMarker('uni-${u.id}', LatLng(u.latitude!, u.longitude!), u.name,
              BitmapDescriptor.hueRed));
        }
      }
    }
    return markers;
  }

  Widget _filters() {
    return Container(
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: Colors.white,
        borderRadius: BorderRadius.circular(16),
        border: Border.all(color: AppColors.border),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const Text('DIRECTION', style: AppText.fieldLabel),
          const SizedBox(height: 8),
          SizedBox(
            width: double.infinity,
            child: SegmentedButton<String>(
              segments: const [
                ButtonSegment(value: 'TO_UNIVERSITY', label: Text('To university')),
                ButtonSegment(value: 'FROM_UNIVERSITY', label: Text('From university')),
              ],
              selected: {_direction},
              onSelectionChanged: (s) {
                setState(() {
                  _direction = s.first;
                  _result = null;
                });
                if (!_fromUni || _dropoff != null) _search();
              },
            ),
          ),
          const SizedBox(height: 16),
          const Text('UNIVERSITY', style: AppText.fieldLabel),
          const SizedBox(height: 8),
          Container(
            height: 52,
            padding: const EdgeInsets.symmetric(horizontal: 14),
            decoration: BoxDecoration(
              color: AppColors.field,
              borderRadius: BorderRadius.circular(12),
            ),
            child: DropdownButtonHideUnderline(
              child: DropdownButton<int?>(
                isExpanded: true,
                value: _universityId,
                items: [
                  const DropdownMenuItem<int?>(value: null, child: Text('All universities')),
                  ..._universities.map(
                    (u) => DropdownMenuItem<int?>(
                      value: u.id,
                      child: Text(u.name, overflow: TextOverflow.ellipsis),
                    ),
                  ),
                ],
                onChanged: (v) {
                  setState(() => _universityId = v);
                  if (_pickup != null) _search();
                },
              ),
            ),
          ),
          const SizedBox(height: 16),
          LocationPickRow(
            label: 'Pickup',
            value: _pickup?.displayLabel,
            placeholder: 'Tap to choose your pickup point',
            onPick: () => _pick(pickup: true),
            onUseMyLocation: _locate,
            busy: _locating,
          ),
          if (_fromUni) ...[
            const SizedBox(height: 14),
            LocationPickRow(
              label: 'Where are you going?',
              value: _dropoff?.displayLabel,
              placeholder: 'Tap to choose your destination',
              onPick: () => _pick(pickup: false),
            ),
          ],
          const SizedBox(height: 16),
          PrimaryButton(label: 'Find drivers now', onPressed: _search, loading: _searching),
        ],
      ),
    );
  }

  /// Suitable rides after the optional "female drivers only" filter.
  List<RideOption> get _visibleOptions {
    final list = _result?.suitable ?? const <RideOption>[];
    if (!_femaleDriversOnly) return list;
    return list.where((o) => o.driver?.isFemale == true || o.trip.femaleOnly).toList();
  }

  Widget _option(RideOption o) {
    return Padding(
      padding: const EdgeInsets.only(bottom: 14),
      child: DriverOfferCard(
        option: o,
        busy: _requestingId == o.trip.id,
        enabled: _requestingId == null,
        onRequest: () => _request(o),
      ),
    );
  }

  /// "2 drivers nearby" over the map, as in the presentation.
  Widget _nearbyBadge() {
    final n = _visibleOptions.length;
    final text = _searching
        ? 'Looking for drivers…'
        : (_result == null ? 'Instant booking' : '$n driver${n == 1 ? '' : 's'} nearby');
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 5),
      decoration: BoxDecoration(
        color: Colors.white,
        borderRadius: BorderRadius.circular(20),
        boxShadow: const [BoxShadow(color: AppColors.shadow, blurRadius: 8)],
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          const Icon(Icons.directions_car_rounded, size: 14, color: AppColors.primary),
          const SizedBox(width: 5),
          Text(text, style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w700)),
        ],
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final result = _result;
    return Scaffold(
      appBar: AppBar(
        title: const Text('Instant booking', style: TextStyle(fontWeight: FontWeight.w700)),
      ),
      body: RefreshIndicator(
        onRefresh: _search,
        child: ListView(
          physics: const AlwaysScrollableScrollPhysics(),
          padding: const EdgeInsets.all(20),
          children: [
            Stack(
              children: [
                MapCard(markers: _markers(), height: 200, showMyLocation: _pickup != null),
                Positioned(top: 10, left: 10, child: _nearbyBadge()),
              ],
            ),
            const SizedBox(height: 14),
            _filters(),
            const SizedBox(height: 16),
            if (_error != null) MessageBanner(message: _error!),
            if (_searching && result == null)
              const Padding(
                padding: EdgeInsets.symmetric(vertical: 32),
                child: Center(child: CircularProgressIndicator()),
              ),
            if (result != null) ...[
              if (result.estimated)
                const MessageBanner(message: 'Google Maps is not available right now: times are approximate.'),
              if (result.note != null)
                Padding(
                  padding: const EdgeInsets.only(bottom: 12),
                  child: Text(result.note!, style: AppText.caption),
                ),
              Align(
                alignment: Alignment.centerLeft,
                child: FilterChip(
                  label: const Text('Female drivers only'),
                  selected: _femaleDriversOnly,
                  onSelected: (v) => setState(() => _femaleDriversOnly = v),
                ),
              ),
              const SizedBox(height: 10),
              Row(
                children: [
                  const Expanded(child: Text('Available drivers', style: AppText.cardTitle)),
                  Text('${_visibleOptions.length} found', style: AppText.caption),
                ],
              ),
              const SizedBox(height: 10),
              ..._visibleOptions.map(_option),
              if (_visibleOptions.isEmpty && result.suitable.isNotEmpty)
                const Padding(
                  padding: EdgeInsets.symmetric(vertical: 20),
                  child: Center(
                    child: Text(
                      'No female driver is available right now.\nTurn the filter off to see every driver.',
                      textAlign: TextAlign.center,
                      style: TextStyle(color: AppColors.textMuted, fontWeight: FontWeight.w600),
                    ),
                  ),
                ),
              if (result.notSuitable.isNotEmpty)
                ExpansionTile(
                  tilePadding: EdgeInsets.zero,
                  title: Text(
                    '${result.notSuitable.length} other ride${result.notSuitable.length == 1 ? '' : 's'} not on your way',
                    style: AppText.caption,
                  ),
                  children: [
                    for (final o in result.notSuitable)
                      ListTile(
                        contentPadding: EdgeInsets.zero,
                        dense: true,
                        title: Text('${o.trip.driverName} · ${o.trip.fromLocation} → ${o.trip.toLocation}'),
                        subtitle: Text((o.match?.reasons ?? const <String>[]).join('\n')),
                      ),
                  ],
                ),
            ],
          ],
        ),
      ),
    );
  }
}
