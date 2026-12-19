import 'package:flutter/material.dart';
import '../../core/theme/app_colors.dart';
import '../../core/theme/app_spacing.dart';
import '../../core/theme/app_text.dart';
import '../../core/widgets/app_card.dart';
import '../../core/widgets/brand_app_bar.dart';
import '../../core/widgets/empty_state.dart';
import '../../core/widgets/message_banner.dart';
import '../../core/widgets/section_header.dart';
import '../../core/widgets/trip_card.dart';
import '../../core/widgets/user_header_card.dart';
import '../../models/booking.dart';
import '../../services/api_service.dart';
import '../../services/session_service.dart';
import '../auth/login_screen.dart';
import '../../core/widgets/link_row.dart';
import '../maps/instant_ride_screen.dart';
import '../maps/live_tracking_screen.dart';

class PassengerHomeTab extends StatefulWidget {
  final String fullName;
  final ValueChanged<int> onGoTo;

  const PassengerHomeTab({
    super.key,
    required this.fullName,
    required this.onGoTo,
  });

  @override
  State<PassengerHomeTab> createState() => _PassengerHomeTabState();
}

class _PassengerHomeTabState extends State<PassengerHomeTab> {
  List<Booking> _bookings = [];
  bool _loading = true;
  String? _error;

  @override
  void initState() {
    super.initState();
    _load();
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

  Future<void> _load() async {
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      final list = await ApiService.myBookings();
      if (!mounted) return;
      setState(() => _bookings = list);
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

  // Google Maps (added): Instant Ride
  Future<void> _openInstantRide() async {
    final requested = await Navigator.push<bool>(
      context,
      MaterialPageRoute(builder: (_) => const InstantRideScreen()),
    );
    if (!mounted) return;
    if (requested == true) {
      widget.onGoTo(2);
    } else {
      _load();
    }
  }

  Widget _quickAction(IconData icon, String label, VoidCallback onTap) {
    return Expanded(
      child: AppCard(
        onTap: onTap,
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Container(
              width: 44,
              height: 44,
              decoration: BoxDecoration(
                color: AppColors.infoBg,
                borderRadius: BorderRadius.circular(12),
              ),
              child: Icon(icon, color: AppColors.primary),
            ),
            const SizedBox(height: 12),
            Text(label, style: AppText.cardTitle),
          ],
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final now = DateTime.now();
    final upcoming = _bookings
        .where((b) => b.trip.departureTime.isAfter(now))
        .toList();
    final confirmed = upcoming.where((b) => b.status == 'CONFIRMED').toList()
      ..sort((a, b) => a.trip.departureTime.compareTo(b.trip.departureTime));
    final pendingCount = upcoming.where((b) => b.status == 'PENDING').length;
    final next = confirmed.isEmpty ? null : confirmed.first;

    return Scaffold(
      appBar: const BrandAppBar(),
      body: RefreshIndicator(
        onRefresh: _load,
        child: ListView(
          physics: const AlwaysScrollableScrollPhysics(),
          padding: const EdgeInsets.all(AppSpacing.xl),
          children: [
            UserHeaderCard(fullName: widget.fullName, roleLabel: 'Passenger'),
            const SizedBox(height: AppSpacing.lg),
            Row(
              children: [
                _quickAction(
                  Icons.search_rounded,
                  'Find a trip',
                  () => widget.onGoTo(1),
                ),
                const SizedBox(width: AppSpacing.md),
                _quickAction(Icons.bolt_rounded, 'Ride now', _openInstantRide),
                const SizedBox(width: AppSpacing.md),
                _quickAction(
                  Icons.commute_outlined,
                  'My rides',
                  () => widget.onGoTo(2),
                ),
              ],
            ),
            if (pendingCount > 0) ...[
              const SizedBox(height: AppSpacing.lg),
              AppCard(
                onTap: () => widget.onGoTo(2),
                child: Row(
                  children: [
                    const Icon(
                      Icons.hourglass_top_rounded,
                      color: AppColors.warning,
                    ),
                    const SizedBox(width: 10),
                    Expanded(
                      child: Text(
                        '$pendingCount request${pendingCount == 1 ? '' : 's'} waiting for a driver reply',
                        style: AppText.body,
                      ),
                    ),
                    const Icon(
                      Icons.chevron_right_rounded,
                      color: AppColors.textMuted,
                    ),
                  ],
                ),
              ),
            ],
            const SizedBox(height: AppSpacing.xxl),
            const SectionHeader(title: 'Your next ride'),
            if (_error != null) MessageBanner(message: _error!),
            if (_loading && _bookings.isEmpty)
              const Padding(
                padding: EdgeInsets.symmetric(vertical: 32),
                child: Center(child: CircularProgressIndicator()),
              )
            else if (next != null)
              TripCard(
                trip: next.trip,
                showDriver: true,
                onTap: () => widget.onGoTo(2),
                // Google Maps (added)
                footer: next.trip.isTrackable
                    ? InkWell(
                        onTap: () => Navigator.push(
                          context,
                          MaterialPageRoute(
                            builder: (_) => LiveTrackingScreen(
                              tripId: next.trip.id,
                              title: '${next.trip.fromLocation} to ${next.trip.toLocation}',
                            ),
                          ),
                        ),
                        child: const LinkRow(
                          icon: Icons.my_location_rounded,
                          label: 'Track driver live',
                        ),
                      )
                    : null,
              )
            else if (_error == null)
              AppCard(
                padding: EdgeInsets.zero,
                child: EmptyState(
                  icon: Icons.directions_car_outlined,
                  title: 'No upcoming rides',
                  message: 'Find a trip and send a request to a driver.',
                  action: FilledButton(
                    onPressed: () => widget.onGoTo(1),
                    child: const Text('Find a trip'),
                  ),
                ),
              ),
          ],
        ),
      ),
    );
  }
}
