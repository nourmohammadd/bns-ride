import 'package:flutter/material.dart';
import '../../core/theme/app_colors.dart';
import '../../core/widgets/app_card.dart';
import '../../core/widgets/empty_state.dart';
import '../../core/widgets/link_row.dart';
import '../../core/widgets/message_banner.dart';
import '../../core/widgets/trip_card.dart';
import '../../models/trip.dart';

class DriverTripsTab extends StatefulWidget {
  final List<Trip> trips;
  final bool loading;
  final String? error;
  final Future<void> Function() onRefresh;
  final VoidCallback onCreateTrip;
  final ValueChanged<Trip> onOpenTrip;

  const DriverTripsTab({
    super.key,
    required this.trips,
    required this.loading,
    required this.error,
    required this.onRefresh,
    required this.onCreateTrip,
    required this.onOpenTrip,
  });

  @override
  State<DriverTripsTab> createState() => _DriverTripsTabState();
}

class _DriverTripsTabState extends State<DriverTripsTab> {
  bool _showHistory = false;

  bool _isUpcoming(Trip t, DateTime now) =>
      t.status == 'IN_PROGRESS' ||
      ((t.status == 'OPEN' || t.status == 'FULL') &&
          t.departureTime.isAfter(now.subtract(const Duration(minutes: 60))));

  @override
  Widget build(BuildContext context) {
    final now = DateTime.now();
    final upcoming = widget.trips.where((t) => _isUpcoming(t, now)).toList()
      ..sort((a, b) => a.departureTime.compareTo(b.departureTime));
    final history = widget.trips.where((t) => !_isUpcoming(t, now)).toList()
      ..sort((a, b) => b.departureTime.compareTo(a.departureTime));
    final shown = _showHistory ? history : upcoming;

    return Scaffold(
      appBar: AppBar(title: const Text('My trips')),
      floatingActionButton: FloatingActionButton.extended(
        onPressed: widget.onCreateTrip,
        backgroundColor: AppColors.primary,
        foregroundColor: Colors.white,
        icon: const Icon(Icons.add_rounded),
        label: const Text('New trip'),
      ),
      body: RefreshIndicator(
        onRefresh: widget.onRefresh,
        child: ListView(
          physics: const AlwaysScrollableScrollPhysics(),
          padding: const EdgeInsets.fromLTRB(20, 20, 20, 100),
          children: [
            SizedBox(
              width: double.infinity,
              child: SegmentedButton<bool>(
                segments: [
                  ButtonSegment(
                    value: false,
                    label: Text('Upcoming (${upcoming.length})'),
                  ),
                  ButtonSegment(
                    value: true,
                    label: Text('History (${history.length})'),
                  ),
                ],
                selected: {_showHistory},
                onSelectionChanged: (s) =>
                    setState(() => _showHistory = s.first),
              ),
            ),
            const SizedBox(height: 16),
            if (widget.error != null) MessageBanner(message: widget.error!),
            if (widget.loading && widget.trips.isEmpty)
              const Padding(
                padding: EdgeInsets.symmetric(vertical: 32),
                child: Center(child: CircularProgressIndicator()),
              )
            else if (shown.isEmpty && widget.error == null)
              AppCard(
                padding: EdgeInsets.zero,
                child: EmptyState(
                  icon: _showHistory
                      ? Icons.history_rounded
                      : Icons.route_rounded,
                  title: _showHistory ? 'No past trips' : 'No upcoming trips',
                  message: _showHistory
                      ? 'Completed and cancelled trips will show here.'
                      : 'Tap "New trip" to publish your first one.',
                ),
              )
            else
              ...shown.map(
                (t) => Padding(
                  padding: const EdgeInsets.only(bottom: 12),
                  child: Opacity(
                    opacity: _showHistory ? 0.65 : 1,
                    child: TripCard(
                      trip: t,
                      onTap: () => widget.onOpenTrip(t),
                      footer: const LinkRow(
                        icon: Icons.people_outline_rounded,
                        label: 'View requests',
                      ),
                    ),
                  ),
                ),
              ),
          ],
        ),
      ),
    );
  }
}
