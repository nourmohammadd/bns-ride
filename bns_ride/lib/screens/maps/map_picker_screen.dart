import 'package:flutter/material.dart';
import 'package:google_maps_flutter/google_maps_flutter.dart';
import '../../core/theme/app_colors.dart';
import '../../core/theme/app_text.dart';
import '../../core/utils/geo.dart';
import '../../core/widgets/primary_button.dart';
import '../../services/location_service.dart';

/// A point chosen on the map, with an optional short name typed by the user.
class MapPickerResult {
  final LatLng point;
  final String? label;

  const MapPickerResult(this.point, {this.label});

  String get displayLabel =>
      (label != null && label!.trim().isNotEmpty)
          ? label!.trim()
          : 'Pinned location (${point.latitude.toStringAsFixed(4)}, ${point.longitude.toStringAsFixed(4)})';
}

/// Full-screen map: move the map under the pin, then confirm (added for Google Maps).
class MapPickerScreen extends StatefulWidget {
  final String title;
  final LatLng? initial;
  final String? initialLabel;
  final bool askLabel;

  const MapPickerScreen({
    super.key,
    required this.title,
    this.initial,
    this.initialLabel,
    this.askLabel = true,
  });

  @override
  State<MapPickerScreen> createState() => _MapPickerScreenState();
}

class _MapPickerScreenState extends State<MapPickerScreen> {
  GoogleMapController? _controller;
  late LatLng _center = widget.initial ?? defaultMapCenter;
  late final TextEditingController _label =
      TextEditingController(text: widget.initialLabel ?? '');
  bool _locating = false;
  bool _myLocationAllowed = false;

  @override
  void initState() {
    super.initState();
    LocationService.hasPermission().then((ok) {
      if (mounted) setState(() => _myLocationAllowed = ok);
    });
    if (widget.initial == null) {
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (mounted) _goToMyLocation(quiet: true);
      });
    }
  }

  @override
  void dispose() {
    _label.dispose();
    _controller?.dispose();
    super.dispose();
  }

  Future<void> _goToMyLocation({bool quiet = false}) async {
    setState(() => _locating = true);
    final r = await LocationService.current();
    if (!mounted) return;
    setState(() => _locating = false);
    final p = r.position;
    if (p == null) {
      if (!quiet && r.problem != null) LocationService.showProblem(context, r.problem!);
      return;
    }
    final here = LatLng(p.latitude, p.longitude);
    setState(() {
      _center = here;
      _myLocationAllowed = true;
    });
    try {
      await _controller?.animateCamera(CameraUpdate.newLatLngZoom(here, 16));
    } catch (_) {}
  }

  /// Tap (or long-press) a spot: the map slides so the pin sits on it.
  Future<void> _moveTo(LatLng point) async {
    setState(() => _center = point);
    try {
      await _controller?.animateCamera(CameraUpdate.newLatLng(point));
    } catch (_) {}
  }

  void _confirm() {
    Navigator.pop(
      context,
      MapPickerResult(_center, label: _label.text.trim().isEmpty ? null : _label.text.trim()),
    );
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        title: Text(widget.title, style: const TextStyle(fontWeight: FontWeight.w700)),
      ),
      body: Stack(
        children: [
          GoogleMap(
            initialCameraPosition: CameraPosition(target: _center, zoom: 15),
            onMapCreated: (c) => _controller = c,
            onCameraMove: (position) => _center = position.target,
            // refresh the coordinates shown below once the map stops moving
            onCameraIdle: () {
              if (mounted) setState(() {});
            },
            onTap: _moveTo,
            onLongPress: _moveTo,
            myLocationEnabled: _myLocationAllowed,
            myLocationButtonEnabled: false,
            zoomControlsEnabled: false,
            mapToolbarEnabled: false,
          ),
          // the pin's tip marks the chosen point (the centre of the map)
          const IgnorePointer(
            child: Center(
              child: Padding(
                padding: EdgeInsets.only(bottom: 44),
                child: Icon(Icons.location_on, size: 46, color: AppColors.error),
              ),
            ),
          ),
          Positioned(
            right: 16,
            top: 16,
            child: FloatingActionButton.small(
              heroTag: 'my-location',
              backgroundColor: Colors.white,
              foregroundColor: AppColors.primary,
              onPressed: _locating ? null : () => _goToMyLocation(),
              child: _locating
                  ? const SizedBox(
                      width: 18,
                      height: 18,
                      child: CircularProgressIndicator(strokeWidth: 2),
                    )
                  : const Icon(Icons.my_location),
            ),
          ),
        ],
      ),
      bottomNavigationBar: SafeArea(
        child: Container(
          padding: const EdgeInsets.fromLTRB(16, 12, 16, 12),
          color: Colors.white,
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              const Text(
                'Tap the exact spot on the map, or drag the map under the pin',
                style: AppText.caption,
              ),
              const SizedBox(height: 2),
              Text(
                'Selected: ${_center.latitude.toStringAsFixed(5)}, ${_center.longitude.toStringAsFixed(5)}',
                style: AppText.caption.copyWith(fontWeight: FontWeight.w700, color: AppColors.textDark),
              ),
              if (widget.askLabel) ...[
                const SizedBox(height: 8),
                TextField(
                  controller: _label,
                  maxLength: 120,
                  decoration: const InputDecoration(
                    hintText: 'Short name (optional), e.g. Al-Manara square',
                    counterText: '',
                  ),
                ),
              ],
              const SizedBox(height: 10),
              PrimaryButton(label: 'Confirm this location', onPressed: _confirm),
            ],
          ),
        ),
      ),
    );
  }
}
