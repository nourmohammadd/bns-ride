import 'package:flutter/foundation.dart';
import 'package:flutter/gestures.dart';
import 'package:flutter/material.dart';
import 'package:google_maps_flutter/google_maps_flutter.dart';
import '../theme/app_colors.dart';
import '../utils/geo.dart';

// Google Maps integration (added): a map that sits inside a scrolling screen and keeps
// every marker and the route in view.

Marker mapMarker(String id, LatLng position, String title, double hue, {String? snippet}) {
  return Marker(
    markerId: MarkerId(id),
    position: position,
    infoWindow: InfoWindow(title: title, snippet: snippet),
    icon: BitmapDescriptor.defaultMarkerWithHue(hue),
  );
}

class MapCard extends StatefulWidget {
  final Set<Marker> markers;
  final List<LatLng> route;
  final double height;
  final bool showMyLocation;

  const MapCard({
    super.key,
    required this.markers,
    this.route = const [],
    this.height = 220,
    this.showMyLocation = false,
  });

  @override
  State<MapCard> createState() => _MapCardState();
}

class _MapCardState extends State<MapCard> {
  GoogleMapController? _controller;
  String _fittedKey = '';

  List<LatLng> get _points => [
    ...widget.markers.map((m) => m.position),
    ...widget.route,
  ];

  @override
  void didUpdateWidget(covariant MapCard oldWidget) {
    super.didUpdateWidget(oldWidget);
    WidgetsBinding.instance.addPostFrameCallback((_) => _fit());
  }

  @override
  void dispose() {
    _controller?.dispose();
    super.dispose();
  }

  Future<void> _fit() async {
    final controller = _controller;
    final bounds = boundsOf(_points);
    if (controller == null || bounds == null || !mounted) return;
    // only move the camera when what has to be visible really changed (avoids jumping)
    final key = [
      bounds.southwest.latitude,
      bounds.southwest.longitude,
      bounds.northeast.latitude,
      bounds.northeast.longitude,
    ].map((v) => v.toStringAsFixed(3)).join(',');
    if (key == _fittedKey) return;
    _fittedKey = key;
    try {
      await controller.animateCamera(CameraUpdate.newLatLngBounds(bounds, 48));
    } catch (_) {
      // the map may not have its size yet; try again on the next update
      _fittedKey = '';
    }
  }

  @override
  Widget build(BuildContext context) {
    final points = _points;
    return ClipRRect(
      borderRadius: BorderRadius.circular(16),
      child: SizedBox(
        height: widget.height,
        child: GoogleMap(
          initialCameraPosition: CameraPosition(
            target: points.isEmpty ? defaultMapCenter : points.first,
            zoom: 13,
          ),
          markers: widget.markers,
          polylines: widget.route.length < 2
              ? <Polyline>{}
              : {
                  Polyline(
                    polylineId: const PolylineId('route'),
                    points: widget.route,
                    width: 5,
                    color: AppColors.primary,
                  ),
                },
          myLocationEnabled: widget.showMyLocation,
          myLocationButtonEnabled: false,
          zoomControlsEnabled: false,
          mapToolbarEnabled: false,
          gestureRecognizers: <Factory<OneSequenceGestureRecognizer>>{
            Factory<OneSequenceGestureRecognizer>(() => EagerGestureRecognizer()),
          },
          onMapCreated: (c) {
            _controller = c;
            Future.delayed(const Duration(milliseconds: 350), _fit);
          },
        ),
      ),
    );
  }
}
