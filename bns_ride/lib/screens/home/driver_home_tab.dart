import 'package:flutter/material.dart';
import '../../core/theme/app_colors.dart';
import '../../core/theme/app_spacing.dart';
import '../../core/theme/app_text.dart';
import '../../core/widgets/app_card.dart';
import '../../core/widgets/brand_app_bar.dart';
import '../../core/widgets/empty_state.dart';
import '../../core/widgets/link_row.dart';
import '../../core/widgets/message_banner.dart';
import '../../core/widgets/primary_button.dart';
import '../../core/widgets/section_header.dart';
import '../../core/widgets/trip_card.dart';
import '../../core/widgets/user_header_card.dart';
import '../../models/trip.dart';
import '../../core/widgets/verification_banner.dart';
import '../../models/driver_verification.dart';

class DriverHomeTab extends StatelessWidget {
  final String fullName;
  final List<Trip> trips;
  final bool loading;
  final String? error;
  final Future<void> Function() onRefresh;
  final VoidCallback onCreateTrip;
  final ValueChanged<Trip> onOpenTrip;
  final VoidCallback onSeeAll;
  final VerificationSummary? verification;
  final VoidCallback? onOpenVerification;

  const DriverHomeTab({
    super.key,
    required this.fullName,
    required this.trips,
    required this.loading,
    required this.error,
    required this.onRefresh,
    required this.onCreateTrip,
    required this.onOpenTrip,
    required this.onSeeAll,
    this.verification,
    this.onOpenVerification,
  });

  List<Trip> _upcoming() {
    final now = DateTime.now();
    final list = trips
        .where(
          (t) =>
              t.status == 'IN_PROGRESS' ||
              ((t.status == 'OPEN' || t.status == 'FULL') &&
                  t.departureTime.isAfter(
                    now.subtract(const Duration(minutes: 60)),
                  )),
        )
        .toList();
    list.sort((a, b) => a.departureTime.compareTo(b.departureTime));
    return list;
  }

  Widget _stat(IconData icon, String value, String label) {
    return Expanded(
      child: AppCard(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Icon(icon, color: AppColors.primary),
            const SizedBox(height: 10),
            Text(
              value,
              style: const TextStyle(
                fontSize: 26,
                fontWeight: FontWeight.w800,
                color: AppColors.textDark,
              ),
            ),
            const SizedBox(height: 2),
            Text(label, style: AppText.caption),
          ],
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final upcoming = _upcoming();
    final next = upcoming.isEmpty ? null : upcoming.first;
    final freeSeats = upcoming.fold<int>(0, (sum, t) => sum + t.availableSeats);

    return Scaffold(
      appBar: const BrandAppBar(),
      body: RefreshIndicator(
        onRefresh: onRefresh,
        child: ListView(
          physics: const AlwaysScrollableScrollPhysics(),
          padding: const EdgeInsets.all(AppSpacing.xl),
          children: [
            UserHeaderCard(fullName: fullName, roleLabel: 'Driver'),
            if (verification != null && onOpenVerification != null) ...[
              const SizedBox(height: AppSpacing.lg),
              VerificationBanner(
                summary: verification!,
                onTap: onOpenVerification!,
              ),
            ],
            const SizedBox(height: AppSpacing.lg),
            Row(
              children: [
                _stat(
                  Icons.event_available_rounded,
                  '${upcoming.length}',
                  'Upcoming trips',
                ),
                const SizedBox(width: AppSpacing.md),
                _stat(Icons.event_seat_outlined, '$freeSeats', 'Free seats'),
              ],
            ),
            const SizedBox(height: AppSpacing.lg),
            PrimaryButton(label: 'Create New Trip', onPressed: onCreateTrip),
            const SizedBox(height: AppSpacing.xxl),
            SectionHeader(
              title: 'Next trip',
              trailing: TextButton(
                onPressed: onSeeAll,
                child: const Text('See all'),
              ),
            ),
            if (error != null) MessageBanner(message: error!),
            if (loading && trips.isEmpty)
              const Padding(
                padding: EdgeInsets.symmetric(vertical: 32),
                child: Center(child: CircularProgressIndicator()),
              )
            else if (next != null)
              TripCard(
                trip: next,
                onTap: () => onOpenTrip(next),
                footer: const LinkRow(
                  icon: Icons.people_outline_rounded,
                  label: 'View requests',
                ),
              )
            else if (error == null)
              const AppCard(
                padding: EdgeInsets.zero,
                child: EmptyState(
                  icon: Icons.route_rounded,
                  title: 'No upcoming trips',
                  message: 'Create a trip so students can request a seat.',
                ),
              ),
          ],
        ),
      ),
    );
  }
}
