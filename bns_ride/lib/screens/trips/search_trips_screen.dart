import 'package:flutter/material.dart';
import '../../core/theme/app_colors.dart';
import '../../core/theme/app_text.dart';
import '../../core/utils/format.dart';
import '../../core/widgets/message_banner.dart';
import '../../core/widgets/trip_card.dart';
import '../../models/trip.dart';
import '../../models/university.dart';
import '../../services/api_service.dart';
import '../../services/session_service.dart';
import '../auth/login_screen.dart';
import 'package:google_maps_flutter/google_maps_flutter.dart';
import '../../core/widgets/location_pick_row.dart';
import '../../core/widgets/match_chips.dart';
import '../../models/maps_models.dart';
import '../../services/location_service.dart';
import '../maps/map_picker_screen.dart';

class SearchTripsScreen extends StatefulWidget {
  const SearchTripsScreen({super.key});

  @override
  State<SearchTripsScreen> createState() => _SearchTripsScreenState();
}

class _SearchTripsScreenState extends State<SearchTripsScreen> {
  List<University> _universities = [];
  List<Trip> _trips = [];
  int? _universityId;
  String _direction = 'ALL';
  DateTime? _date;
  bool _loading = true;
  int? _bookingId;
  String? _error;

  // ---------------- Google Maps (added) ----------------
  MapPickerResult? _point; // pickup (to uni) or drop-off (from uni)
  TimeOfDay? _preferredTime;
  RideSearchResult? _smart;
  bool _locating = false;

  bool get _smartMode => _point != null && _direction != 'ALL';

  /// The driver's car for this trip, when the ranked search returned it (added).
  VehicleInfo? _vehicleFor(Trip t) {
    for (final o in _smart?.suitable ?? const <RideOption>[]) {
      if (o.trip.id == t.id) return o.driver?.vehicle;
    }
    return null;
  }

  MatchInfo? _matchFor(Trip t) {
    for (final o in _smart?.suitable ?? const <RideOption>[]) {
      if (o.trip.id == t.id) return o.match;
    }
    return null;
  }

  Future<void> _pickPoint() async {
    final result = await Navigator.push<MapPickerResult>(
      context,
      MaterialPageRoute(
        builder: (_) => MapPickerScreen(
          title: _direction == 'FROM_UNIVERSITY' ? 'Your drop-off' : 'Your pickup',
          initial: _point?.point,
          initialLabel: _point?.label,
        ),
      ),
    );
    if (result == null || !mounted) return;
    setState(() => _point = result);
    _search();
  }

  Future<void> _useMyLocation() async {
    setState(() => _locating = true);
    final r = await LocationService.current();
    if (!mounted) return;
    setState(() => _locating = false);
    final p = r.position;
    if (p == null) {
      if (r.problem != null) LocationService.showProblem(context, r.problem!);
      return;
    }
    setState(
      () => _point = MapPickerResult(LatLng(p.latitude, p.longitude), label: 'My current location'),
    );
    _search();
  }

  Future<void> _pickPreferredTime() async {
    final picked = await showTimePicker(
      context: context,
      initialTime: _preferredTime ?? const TimeOfDay(hour: 8, minute: 0),
      helpText: 'Preferred pickup time',
    );
    if (picked == null || !mounted) return;
    setState(() => _preferredTime = picked);
    _search();
  }

  /// Pickup (to university) or drop-off (from university) sent with the seat request.
  Map<String, dynamic>? _bookingLocationFor(Trip t) {
    final p = _point;
    if (p == null) return null;
    DateTime? preferred;
    final pt = _preferredTime;
    if (pt != null) {
      final d = t.departureTime;
      preferred = DateTime(d.year, d.month, d.day, pt.hour, pt.minute);
    }
    return t.isToUniversity
        ? ApiService.bookingLocation(
            pickupLatitude: p.point.latitude,
            pickupLongitude: p.point.longitude,
            pickupLabel: p.label,
            requestedPickupTime: preferred,
          )
        : ApiService.bookingLocation(
            dropoffLatitude: p.point.latitude,
            dropoffLongitude: p.point.longitude,
            dropoffLabel: p.label,
            requestedPickupTime: preferred,
          );
  }

  List<Widget> _smartExtras() {
    final smart = _smart;
    if (smart == null) return const [];
    return [
      if (smart.note != null)
        Padding(
          padding: const EdgeInsets.only(top: 4, bottom: 8),
          child: Text(smart.note!, style: AppText.caption),
        ),
      if (smart.notSuitable.isNotEmpty)
        ExpansionTile(
          tilePadding: EdgeInsets.zero,
          title: Text(
            '${smart.notSuitable.length} trip${smart.notSuitable.length == 1 ? '' : 's'} not on your way',
            style: AppText.caption,
          ),
          children: [
            for (final o in smart.notSuitable)
              ListTile(
                contentPadding: EdgeInsets.zero,
                dense: true,
                title: Text(
                  '${o.trip.driverName} · ${o.trip.fromLocation} → ${o.trip.toLocation} · ${formatTripTime(o.trip.departureTime)}',
                ),
                subtitle: Text((o.match?.reasons ?? const <String>[]).join('\n')),
              ),
          ],
        ),
    ];
  }

  @override
  void initState() {
    super.initState();
    _init();
  }

  Future<void> _init() async {
    try {
      final unis = await ApiService.universities();
      if (!mounted) return;
      setState(() => _universities = unis);
    } catch (_) {}
    await _search();
  }

  Future<void> _goToLogin() async {
    await SessionService.clear();
    if (!mounted) return;
    Navigator.pushAndRemoveUntil(
      context,
      MaterialPageRoute(builder: (_) => const LoginScreen()),
      (route) => false,
    );
  }

  Future<void> _search() async {
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      // Google Maps (added): with a point on the map, rank trips by road detour and pickup time
      final point = _point;
      if (_smartMode && point != null) {
        final pt = _preferredTime;
        final smart = await ApiService.scheduledRideSearch(
          direction: _direction,
          latitude: point.point.latitude,
          longitude: point.point.longitude,
          universityId: _universityId,
          date: _date,
          time: pt == null ? null : '${two(pt.hour)}:${two(pt.minute)}',
        );
        if (!mounted) return;
        setState(() {
          _smart = smart;
          _trips = [...smart.suitable.map((o) => o.trip), ...smart.withoutLocation];
        });
        return;
      }
      final trips = await ApiService.searchTrips(
        universityId: _universityId,
        direction: _direction == 'ALL' ? null : _direction,
        date: _date,
      );
      if (!mounted) return;
      setState(() {
        _smart = null;
        _trips = trips;
      });
    } on ApiException catch (e) {
      if (e.statusCode == 401) {
        await _goToLogin();
        return;
      }
      if (mounted) setState(() => _error = e.message);
    } catch (_) {
      if (mounted) {
        setState(() => _error = 'Cannot reach the server. Is it running?');
      }
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  void _snack(String text) {
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(text)));
  }

  Future<void> _book(Trip t) async {
    setState(() => _bookingId = t.id);
    try {
      await ApiService.bookTrip(t.id, location: _bookingLocationFor(t));
      if (!mounted) return;
      _snack('Request sent to the driver');
      await _search();
    } on ApiException catch (e) {
      if (e.statusCode == 401) {
        await _goToLogin();
        return;
      }
      if (mounted) _snack(e.message);
    } catch (_) {
      if (mounted) _snack('Cannot reach the server. Is it running?');
    } finally {
      if (mounted) setState(() => _bookingId = null);
    }
  }

  Future<void> _pickDate() async {
    final now = DateTime.now();
    final picked = await showDatePicker(
      context: context,
      initialDate: _date ?? now,
      firstDate: DateTime(now.year, now.month, now.day),
      lastDate: now.add(const Duration(days: 90)),
    );
    if (picked != null) {
      setState(() => _date = picked);
      _search();
    }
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
                  const DropdownMenuItem<int?>(
                    value: null,
                    child: Text('All universities'),
                  ),
                  ..._universities.map(
                    (u) => DropdownMenuItem<int?>(
                      value: u.id,
                      child: Text(u.name, overflow: TextOverflow.ellipsis),
                    ),
                  ),
                ],
                onChanged: (v) {
                  setState(() => _universityId = v);
                  _search();
                },
              ),
            ),
          ),
          const SizedBox(height: 16),
          const Text('DIRECTION', style: AppText.fieldLabel),
          const SizedBox(height: 8),
          SizedBox(
            width: double.infinity,
            child: SegmentedButton<String>(
              segments: const [
                ButtonSegment(value: 'ALL', label: Text('All')),
                ButtonSegment(value: 'TO_UNIVERSITY', label: Text('To uni')),
                ButtonSegment(
                  value: 'FROM_UNIVERSITY',
                  label: Text('From uni'),
                ),
              ],
              selected: {_direction},
              onSelectionChanged: (s) {
                setState(() => _direction = s.first);
                _search();
              },
            ),
          ),
          const SizedBox(height: 16),
          Row(
            children: [
              Expanded(
                child: OutlinedButton.icon(
                  onPressed: _pickDate,
                  icon: const Icon(Icons.calendar_today_outlined, size: 18),
                  label: Text(_date == null ? 'Any date' : formatDate(_date!)),
                ),
              ),
              if (_date != null)
                IconButton(
                  tooltip: 'Clear date',
                  icon: const Icon(Icons.close_rounded),
                  onPressed: () {
                    setState(() => _date = null);
                    _search();
                  },
                ),
            ],
          ),
          // ---------------- Google Maps (added) ----------------
          const SizedBox(height: 16),
          LocationPickRow(
            label: _direction == 'FROM_UNIVERSITY'
                ? 'Your drop-off (optional)'
                : _direction == 'TO_UNIVERSITY'
                ? 'Your pickup (optional)'
                : 'Your location (optional)',
            value: _point?.displayLabel,
            placeholder: 'Choose on the map to rank trips by road detour',
            onPick: _pickPoint,
            onUseMyLocation: _useMyLocation,
            onClear: () {
              setState(() {
                _point = null;
                _smart = null;
              });
              _search();
            },
            busy: _locating,
          ),
          if (_point != null) ...[
            const SizedBox(height: 10),
            Row(
              children: [
                Expanded(
                  child: OutlinedButton.icon(
                    onPressed: _pickPreferredTime,
                    icon: const Icon(Icons.access_time_rounded, size: 18),
                    label: Text(
                      _preferredTime == null
                          ? 'Any pickup time'
                          : 'Around ${_preferredTime!.format(context)}',
                    ),
                  ),
                ),
                if (_preferredTime != null)
                  IconButton(
                    tooltip: 'Clear time',
                    icon: const Icon(Icons.close_rounded),
                    onPressed: () {
                      setState(() => _preferredTime = null);
                      _search();
                    },
                  ),
              ],
            ),
            if (_direction == 'ALL')
              const Padding(
                padding: EdgeInsets.only(top: 8),
                child: Text(
                  'Choose "To uni" or "From uni" to rank trips by your location.',
                  style: AppText.caption,
                ),
              ),
          ],
        ],
      ),
    );
  }

  Widget _tripItem(Trip t) {
    final busy = _bookingId == t.id;
    return Padding(
      padding: const EdgeInsets.only(bottom: 14),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          TripCard(trip: t, showDriver: true),
          // Google Maps (added): road detour / pickup time for this trip
          if (_matchFor(t) != null) ...[
            const SizedBox(height: 8),
            MatchChips(match: _matchFor(t)!),
          ],
          const SizedBox(height: 8),
          Row(
            children: [
              const Icon(
                Icons.person_outline_rounded,
                size: 18,
                color: AppColors.textMuted,
              ),
              const SizedBox(width: 6),
              Expanded(
                child: Text(
                  _vehicleFor(t) == null ? t.driverName : '${t.driverName} · ${_vehicleFor(t)!.title}',
                  overflow: TextOverflow.ellipsis,
                  style: const TextStyle(
                    color: AppColors.textMuted,
                    fontWeight: FontWeight.w600,
                  ),
                ),
              ),
              FilledButton(
                onPressed: _bookingId != null ? null : () => _book(t),
                child: busy
                    ? const SizedBox(
                        width: 18,
                        height: 18,
                        child: CircularProgressIndicator(
                          strokeWidth: 2,
                          color: Colors.white,
                        ),
                      )
                    : const Text('Request seat'),
              ),
            ],
          ),
        ],
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        title: const Text(
          'Find a trip',
          style: TextStyle(fontWeight: FontWeight.w700),
        ),
      ),
      body: RefreshIndicator(
        onRefresh: _search,
        child: ListView(
          physics: const AlwaysScrollableScrollPhysics(),
          padding: const EdgeInsets.all(20),
          children: [
            _filters(),
            const SizedBox(height: 16),
            if (_error != null) MessageBanner(message: _error!),
            if (_loading && _trips.isEmpty)
              const Padding(
                padding: EdgeInsets.symmetric(vertical: 32),
                child: Center(child: CircularProgressIndicator()),
              )
            else if (_trips.isEmpty && _error == null)
              const Padding(
                padding: EdgeInsets.symmetric(vertical: 32),
                child: Center(
                  child: Text(
                    'No trips match your search',
                    style: TextStyle(
                      color: AppColors.textMuted,
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                ),
              )
            else
              ..._trips.map(_tripItem),
            ..._smartExtras(), // added
          ],
        ),
      ),
    );
  }
}
