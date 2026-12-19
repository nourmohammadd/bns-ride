import 'package:flutter/material.dart';
import 'package:geolocator/geolocator.dart';
import 'package:google_maps_flutter/google_maps_flutter.dart';
import '../../core/theme/app_colors.dart';
import '../../core/theme/app_text.dart';
import '../../core/utils/format.dart';
import '../../core/widgets/bns_text_field.dart';
import '../../core/widgets/message_banner.dart';
import '../../core/widgets/primary_button.dart';
import '../../models/university.dart';
import '../../services/api_service.dart';
import '../../services/session_service.dart';
import '../auth/login_screen.dart';
import '../../core/utils/geo.dart';
import '../../core/widgets/location_pick_row.dart';
import '../../core/widgets/map_card.dart';
import '../../models/maps_models.dart';
import '../../services/location_service.dart';
import '../../services/location_share_service.dart';
import '../maps/map_picker_screen.dart';

class CreateTripScreen extends StatefulWidget {
  /// 'SCHEDULED' (pre-booking) or 'INSTANT' (leave now), chosen before the screen opens (added).
  final String initialRideType;

  const CreateTripScreen({super.key, this.initialRideType = 'SCHEDULED'});

  @override
  State<CreateTripScreen> createState() => _CreateTripScreenState();
}

class _CreateTripScreenState extends State<CreateTripScreen> {
  final _placeController = TextEditingController();

  List<University> _universities = [];
  int? _universityId;
  bool _loadingUnis = true;

  String _direction = 'TO_UNIVERSITY';
  DateTime _date = DateTime.now().add(const Duration(days: 1));
  TimeOfDay _time = const TimeOfDay(hour: 8, minute: 0);
  int _seats = 3;
  bool _femaleOnly = false;
  bool _loading = false;
  String? _error;

  bool get _toUni => _direction == 'TO_UNIVERSITY';

  // ---------------- Google Maps (added) ----------------
  late String _rideType = widget.initialRideType == 'INSTANT' ? 'INSTANT' : 'SCHEDULED';
  int _leaveInMinutes = 10;
  MapPickerResult? _otherPoint; // the non-university end, chosen on the map
  MapPickerResult? _campusPoint; // only when the university has no saved location
  Position? _currentFix; // instant rides start from the driver's GPS position
  bool _locating = false;
  RouteInfo? _route;
  bool _routeLoading = false;
  String _routeKey = '';

  bool get _instant => _rideType == 'INSTANT';

  University? get _university {
    for (final u in _universities) {
      if (u.id == _universityId) return u;
    }
    return null;
  }

  LatLng? get _campus {
    final u = _university;
    if (u != null && u.hasLocation) return LatLng(u.latitude!, u.longitude!);
    return _campusPoint?.point;
  }

  LatLng? get _fixPoint {
    final f = _currentFix;
    return f == null ? null : LatLng(f.latitude, f.longitude);
  }

  LatLng? get _origin =>
      _toUni ? (_instant ? _fixPoint : _otherPoint?.point) : _campus;

  LatLng? get _destination => _toUni ? _campus : _otherPoint?.point;

  @override
  void initState() {
    super.initState();
    _loadUniversities();
    if (_instant) {
      // an instant trip starts from the driver's GPS position
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (mounted && _currentFix == null) _useMyLocation(forOtherEnd: false);
      });
    }
  }

  @override
  void dispose() {
    _placeController.dispose();
    super.dispose();
  }

  Future<void> _loadUniversities() async {
    try {
      final list = await ApiService.universities();
      if (!mounted) return;
      setState(() => _universities = list);
    } catch (_) {
      if (mounted) {
        setState(
          () => _error = 'Could not load universities. Is the server running?',
        );
      }
    } finally {
      if (mounted) setState(() => _loadingUnis = false);
    }
  }

  DateTime get _departure => _instant
      ? DateTime.now().add(Duration(minutes: _leaveInMinutes))
      : DateTime(_date.year, _date.month, _date.day, _time.hour, _time.minute);

  // ---------------- Google Maps (added) ----------------

  Future<void> _useMyLocation({bool forOtherEnd = true}) async {
    setState(() => _locating = true);
    final r = await LocationService.current();
    if (!mounted) return;
    setState(() => _locating = false);
    final p = r.position;
    if (p == null) {
      if (r.problem != null) LocationService.showProblem(context, r.problem!);
      return;
    }
    setState(() {
      _currentFix = p;
      if (forOtherEnd) {
        final typed = _placeController.text.trim();
        _otherPoint = MapPickerResult(
          LatLng(p.latitude, p.longitude),
          label: typed.isEmpty ? null : typed,
        );
      }
    });
    _refreshRoute();
  }

  Future<void> _pickOther() async {
    final typed = _placeController.text.trim();
    final result = await Navigator.push<MapPickerResult>(
      context,
      MaterialPageRoute(
        builder: (_) => MapPickerScreen(
          title: _toUni ? 'Pickup area' : 'Drop-off area',
          initial: _otherPoint?.point ?? _fixPoint,
          initialLabel: _otherPoint?.label ?? (typed.isEmpty ? null : typed),
        ),
      ),
    );
    if (result == null || !mounted) return;
    setState(() {
      _otherPoint = result;
      if (_placeController.text.trim().isEmpty && result.label != null) {
        _placeController.text = result.label!;
      }
    });
    _refreshRoute();
  }

  Future<void> _pickCampus() async {
    final result = await Navigator.push<MapPickerResult>(
      context,
      MaterialPageRoute(
        builder: (_) => MapPickerScreen(
          title: 'University location',
          initial: _campusPoint?.point,
          askLabel: false,
        ),
      ),
    );
    if (result == null || !mounted) return;
    setState(() => _campusPoint = result);
    _refreshRoute();
  }

  /// Road distance and time between the two ends, from the backend (Google Routes API).
  Future<void> _refreshRoute() async {
    final o = _origin;
    final d = _destination;
    if (o == null || d == null) {
      _routeKey = '';
      if (_route != null && mounted) setState(() => _route = null);
      return;
    }
    final key = '${o.latitude},${o.longitude}>${d.latitude},${d.longitude}';
    if (key == _routeKey) return;
    _routeKey = key;
    setState(() => _routeLoading = true);
    try {
      final r = await ApiService.route(
        originLatitude: o.latitude,
        originLongitude: o.longitude,
        destinationLatitude: d.latitude,
        destinationLongitude: d.longitude,
      );
      if (mounted && key == _routeKey) setState(() => _route = r);
    } catch (_) {
      if (mounted && key == _routeKey) setState(() => _route = null);
    } finally {
      if (mounted) setState(() => _routeLoading = false);
    }
  }

  Widget _rideTypeSelector() {
    return SizedBox(
      width: double.infinity,
      child: SegmentedButton<String>(
        segments: const [
          ButtonSegment(
            value: 'SCHEDULED',
            label: Text('Scheduled'),
            icon: Icon(Icons.event_outlined),
          ),
          ButtonSegment(
            value: 'INSTANT',
            label: Text('Instant (now)'),
            icon: Icon(Icons.bolt_rounded),
          ),
        ],
        selected: {_rideType},
        onSelectionChanged: (s) {
          setState(() => _rideType = s.first);
          if (_instant && _currentFix == null) {
            _useMyLocation(forOtherEnd: false);
          }
          _refreshRoute();
        },
      ),
    );
  }

  Widget _leaveInSelector() {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        const Text('LEAVING IN', style: AppText.fieldLabel),
        const SizedBox(height: 8),
        Wrap(
          spacing: 8,
          runSpacing: 8,
          children: [
            for (final m in const [5, 10, 15, 20, 30])
              ChoiceChip(
                label: Text('$m min'),
                selected: _leaveInMinutes == m,
                onSelected: (_) => setState(() => _leaveInMinutes = m),
              ),
          ],
        ),
        const SizedBox(height: 6),
        const Text(
          'Passengers near your route can request a seat until you leave. '
          'Your live location is shared while this ride is open.',
          style: AppText.caption,
        ),
      ],
    );
  }

  /// Straight-line km between the trip's two ends when it is unrealistically long for a
  /// student ride (more than 200 km), otherwise null. On the Android emulator this happens when the
  /// emulator still reports its default location in California.
  double? get _farApartKm {
    final o = _origin;
    final d = _destination;
    if (o == null || d == null) return null;
    final km = Geolocator.distanceBetween(o.latitude, o.longitude, d.latitude, d.longitude) / 1000;
    return km > 200 ? km : null;
  }

  String _farApartMessage(double km) =>
      'The start point is ${km.round()} km from the destination, which is not a real local trip. '
      'Check your GPS position (on an emulator: Extended controls → Location, set a place near the university).';

  List<Widget> _mapSection() {
    final widgets = <Widget>[];
    final fix = _currentFix;
    if (_instant && _toUni) {
      widgets.add(
        LocationPickRow(
          label: 'Start (your current location)',
          value: fix == null
              ? null
              : 'Current GPS position (±${fix.accuracy.round()} m)',
          placeholder: 'Tap to get your GPS position',
          onPick: () => _useMyLocation(forOtherEnd: false),
          busy: _locating,
        ),
      );
    } else {
      widgets.add(
        LocationPickRow(
          label: _toUni ? 'Pickup area on the map' : 'Drop-off area on the map',
          value: _otherPoint?.displayLabel,
          placeholder: _instant
              ? 'Required: tap to choose on the map'
              : 'Optional: improves matching and arrival times',
          onPick: _pickOther,
          onUseMyLocation: () => _useMyLocation(),
          onClear: _instant
              ? null
              : () {
                  setState(() => _otherPoint = null);
                  _refreshRoute();
                },
          busy: _locating,
        ),
      );
    }
    final u = _university;
    if (u != null && !u.hasLocation) {
      widgets
        ..add(const SizedBox(height: 14))
        ..add(
          LocationPickRow(
            label: 'University location on the map',
            value: _campusPoint?.displayLabel,
            placeholder: 'Not saved yet: tap to pin the campus',
            onPick: _pickCampus,
          ),
        );
    }
    final o = _origin;
    final d = _destination;
    if (o != null || d != null) {
      final route = _route;
      final markers = <Marker>{
        if (o != null)
          mapMarker('origin', o, _toUni ? 'Start' : 'University', BitmapDescriptor.hueAzure),
        if (d != null)
          mapMarker('destination', d, _toUni ? 'University' : 'Destination', BitmapDescriptor.hueRed),
      };
      final String summary;
      if (_routeLoading) {
        summary = 'Calculating the road route…';
      } else if (route == null) {
        summary = o == null || d == null
            ? 'Choose both ends to see the road route'
            : 'Road route not available right now';
      } else {
        summary = '${formatDistance(route.distanceMeters)} · ${formatDuration(route.durationSeconds)} by road'
            '${route.estimated ? ' (approximate)' : ''}';
      }
      widgets
        ..add(const SizedBox(height: 14))
        ..add(
          MapCard(
            markers: markers,
            route: decodePolyline(route?.polyline),
            height: 200,
            showMyLocation: fix != null,
          ),
        )
        ..add(
          Padding(
            padding: const EdgeInsets.only(top: 8),
            child: Text(summary, style: AppText.caption),
          ),
        );
      final far = _farApartKm;
      if (far != null) {
        widgets.add(
          Padding(
            padding: const EdgeInsets.only(top: 8),
            child: Text(
              _farApartMessage(far),
              style: const TextStyle(color: AppColors.warning, fontSize: 12.5),
            ),
          ),
        );
      }
    }
    widgets.add(const SizedBox(height: 18));
    return widgets;
  }

  Future<void> _pickDate() async {
    final now = DateTime.now();
    final picked = await showDatePicker(
      context: context,
      initialDate: _date,
      firstDate: DateTime(now.year, now.month, now.day),
      lastDate: now.add(const Duration(days: 90)),
    );
    if (picked != null) setState(() => _date = picked);
  }

  Future<void> _pickTime() async {
    final picked = await showTimePicker(context: context, initialTime: _time);
    if (picked != null) setState(() => _time = picked);
  }

  Future<void> _publish() async {
    final place = _placeController.text.trim();

    if (_universityId == null) {
      setState(() => _error = 'Please choose a university');
      return;
    }
    if (place.isEmpty) {
      setState(() => _error = 'Please enter the location');
      return;
    }
    if (!_departure.isAfter(DateTime.now())) {
      setState(() => _error = 'Departure time must be in the future');
      return;
    }
    // Google Maps (added): an instant ride starts from the driver's current GPS position
    if (_instant && _currentFix == null) {
      await _useMyLocation(forOtherEnd: false);
      if (!mounted) return;
      if (_currentFix == null) {
        setState(
          () => _error =
              'An instant ride needs your current location. Turn on GPS and try again',
        );
        return;
      }
    }
    if (_instant && !_toUni && _otherPoint == null) {
      setState(() => _error = 'Choose where you are going on the map');
      return;
    }
    final far = _farApartKm;
    if (_instant && far != null) {
      setState(() => _error = _farApartMessage(far));
      return;
    }

    setState(() {
      _loading = true;
      _error = null;
    });

    try {
      final origin = _origin;
      final destination = _destination;
      final fix = _currentFix;
      final created = await ApiService.createTrip(
        universityId: _universityId!,
        direction: _direction,
        otherLocation: place,
        departureTime: toServerFormat(_departure),
        seats: _seats,
        femaleOnly: _femaleOnly,
        rideType: _rideType,
        originLatitude: origin?.latitude,
        originLongitude: origin?.longitude,
        destinationLatitude: destination?.latitude,
        destinationLongitude: destination?.longitude,
        currentLatitude: _instant ? fix?.latitude : null,
        currentLongitude: _instant ? fix?.longitude : null,
        currentAccuracy: _instant ? fix?.accuracy : null,
        leaveInMinutes: _instant ? _leaveInMinutes : null,
      );
      // an instant ride is open right now: start sharing the driver's live location
      if (_instant) {
        final id = (created['id'] as num?)?.toInt();
        if (id != null) await LocationShareService.instance.start(id);
      }
      if (!mounted) return;
      Navigator.pop(context, true);
    } on ApiException catch (e) {
      if (!mounted) return;
      if (e.statusCode == 401) {
        await SessionService.clear();
        if (!mounted) return;
        Navigator.pushAndRemoveUntil(
          context,
          MaterialPageRoute(builder: (_) => const LoginScreen()),
          (route) => false,
        );
        return;
      }
      setState(() => _error = e.message);
    } catch (_) {
      if (mounted) {
        setState(() => _error = 'Cannot reach the server. Is it running?');
      }
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  Widget _directionSelector() {
    return SizedBox(
      width: double.infinity,
      child: SegmentedButton<String>(
        segments: const [
          ButtonSegment(value: 'TO_UNIVERSITY', label: Text('To university')),
          ButtonSegment(
            value: 'FROM_UNIVERSITY',
            label: Text('From university'),
          ),
        ],
        selected: {_direction},
        onSelectionChanged: (s) {
          setState(() => _direction = s.first);
          _refreshRoute();
        },
      ),
    );
  }

  Widget _universityDropdown() {
    return Container(
      height: 52,
      padding: const EdgeInsets.symmetric(horizontal: 14),
      decoration: BoxDecoration(
        color: AppColors.field,
        borderRadius: BorderRadius.circular(12),
      ),
      child: DropdownButtonHideUnderline(
        child: DropdownButton<int>(
          isExpanded: true,
          value: _universityId,
          hint: Text(_loadingUnis ? 'Loading...' : 'Select university'),
          items: _universities
              .map(
                (u) => DropdownMenuItem<int>(
                  value: u.id,
                  child: Text(
                    '${u.name} · ${u.city}',
                    overflow: TextOverflow.ellipsis,
                  ),
                ),
              )
              .toList(),
          onChanged: (v) {
            setState(() => _universityId = v);
            _refreshRoute();
          },
        ),
      ),
    );
  }

  Widget _seatsStepper() {
    return Container(
      height: 52,
      decoration: BoxDecoration(
        color: AppColors.field,
        borderRadius: BorderRadius.circular(12),
      ),
      child: Row(
        children: [
          IconButton(
            icon: const Icon(Icons.remove_rounded),
            onPressed: _seats > 1 ? () => setState(() => _seats--) : null,
          ),
          Expanded(
            child: Center(
              child: Text(
                '$_seats',
                style: const TextStyle(
                  fontSize: 18,
                  fontWeight: FontWeight.w800,
                  color: AppColors.textDark,
                ),
              ),
            ),
          ),
          IconButton(
            icon: const Icon(Icons.add_rounded),
            onPressed: _seats < 8 ? () => setState(() => _seats++) : null,
          ),
        ],
      ),
    );
  }

  Widget _femaleOnlyRow() {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 8),
      decoration: BoxDecoration(
        color: AppColors.field,
        borderRadius: BorderRadius.circular(12),
      ),
      child: Row(
        children: [
          const Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  'Female only',
                  style: TextStyle(
                    fontWeight: FontWeight.w700,
                    color: AppColors.textDark,
                  ),
                ),
                SizedBox(height: 2),
                Text(
                  'Restrict passengers to women',
                  style: TextStyle(color: AppColors.textMuted, fontSize: 12),
                ),
              ],
            ),
          ),
          Switch(
            value: _femaleOnly,
            onChanged: (v) => setState(() => _femaleOnly = v),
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
          'Create a trip',
          style: TextStyle(fontWeight: FontWeight.w700),
        ),
      ),
      body: SingleChildScrollView(
        padding: const EdgeInsets.all(20),
        child: Container(
          padding: const EdgeInsets.all(20),
          decoration: BoxDecoration(
            color: Colors.white,
            borderRadius: BorderRadius.circular(16),
            border: Border.all(color: AppColors.border),
          ),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              const Text('RIDE TYPE', style: AppText.fieldLabel),
              const SizedBox(height: 8),
              _rideTypeSelector(),
              const SizedBox(height: 18),
              const Text('DIRECTION', style: AppText.fieldLabel),
              const SizedBox(height: 8),
              _directionSelector(),
              const SizedBox(height: 18),
              const Text('UNIVERSITY', style: AppText.fieldLabel),
              const SizedBox(height: 8),
              _universityDropdown(),
              const SizedBox(height: 18),
              BnsTextField(
                label: _toUni ? 'From (pickup area)' : 'To (drop-off area)',
                hint: _toUni
                    ? 'e.g. Ramallah City Center'
                    : 'e.g. Nablus, Rafidia',
                controller: _placeController,
                textInputAction: TextInputAction.done,
              ),
              const SizedBox(height: 18),
              ..._mapSection(),
              if (_instant)
                _leaveInSelector()
              else
              Row(
                children: [
                  Expanded(
                    child: _PickerField(
                      label: 'Date',
                      value: formatDate(_date),
                      icon: Icons.calendar_today_outlined,
                      onTap: _pickDate,
                    ),
                  ),
                  const SizedBox(width: 12),
                  Expanded(
                    child: _PickerField(
                      label: 'Time',
                      value: _time.format(context),
                      icon: Icons.access_time_rounded,
                      onTap: _pickTime,
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 18),
              const Text('AVAILABLE SEATS', style: AppText.fieldLabel),
              const SizedBox(height: 8),
              _seatsStepper(),
              const SizedBox(height: 14),
              _femaleOnlyRow(),
              const SizedBox(height: 24),
              if (_error != null) MessageBanner(message: _error!),
              PrimaryButton(
                label: _instant ? 'Go online now' : 'Publish trip',
                onPressed: _publish,
                loading: _loading,
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _PickerField extends StatelessWidget {
  final String label;
  final String value;
  final IconData icon;
  final VoidCallback onTap;

  const _PickerField({
    required this.label,
    required this.value,
    required this.icon,
    required this.onTap,
  });

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(label.toUpperCase(), style: AppText.fieldLabel),
        const SizedBox(height: 8),
        Material(
          color: AppColors.field,
          borderRadius: BorderRadius.circular(12),
          child: InkWell(
            onTap: onTap,
            borderRadius: BorderRadius.circular(12),
            child: SizedBox(
              height: 52,
              child: Padding(
                padding: const EdgeInsets.symmetric(horizontal: 14),
                child: Row(
                  children: [
                    Icon(icon, size: 18, color: AppColors.primary),
                    const SizedBox(width: 8),
                    Expanded(
                      child: Text(
                        value,
                        overflow: TextOverflow.ellipsis,
                        style: const TextStyle(
                          fontSize: 14.5,
                          color: AppColors.textDark,
                        ),
                      ),
                    ),
                  ],
                ),
              ),
            ),
          ),
        ),
      ],
    );
  }
}
