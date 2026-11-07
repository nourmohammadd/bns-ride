import 'package:flutter/material.dart';
import '../../core/theme/app_colors.dart';
import '../../core/theme/app_spacing.dart';
import '../../core/theme/app_text.dart';
import '../../core/widgets/app_card.dart';
import '../maps/instant_ride_screen.dart';
import 'search_trips_screen.dart';

// Booking mode (added): the app no longer opens straight on pre-booking. The passenger,
// and the driver, first choose between the two modes of the project presentation:
//   * Instant booking  - a ride right now with a nearby driver
//   * Pre-booking      - a scheduled trip (the existing scheduled search / weekly timetable)

class _ModeCard extends StatelessWidget {
  final IconData icon;
  final Color color;
  final Color background;
  final String tag;
  final String title;
  final String description;
  final VoidCallback onTap;

  const _ModeCard({
    required this.icon,
    required this.color,
    required this.background,
    required this.tag,
    required this.title,
    required this.description,
    required this.onTap,
  });

  @override
  Widget build(BuildContext context) {
    return AppCard(
      onTap: onTap,
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Container(
            width: 52,
            height: 52,
            decoration: BoxDecoration(
              color: background,
              borderRadius: BorderRadius.circular(14),
            ),
            child: Icon(icon, color: color, size: 28),
          ),
          const SizedBox(width: 14),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(tag.toUpperCase(), style: AppText.fieldLabel.copyWith(color: color)),
                const SizedBox(height: 4),
                Text(title, style: AppText.cardTitle),
                const SizedBox(height: 4),
                Text(description, style: AppText.caption),
              ],
            ),
          ),
          const Padding(
            padding: EdgeInsets.only(top: 14),
            child: Icon(Icons.chevron_right_rounded, color: AppColors.textMuted),
          ),
        ],
      ),
    );
  }
}

Widget _instantCard({required String title, required String description, required VoidCallback onTap}) {
  return _ModeCard(
    icon: Icons.bolt_rounded,
    color: AppColors.accentDark,
    background: AppColors.accentSoft,
    tag: 'Instant booking',
    title: title,
    description: description,
    onTap: onTap,
  );
}

Widget _scheduledCard({required String title, required String description, required VoidCallback onTap}) {
  return _ModeCard(
    icon: Icons.event_available_rounded,
    color: AppColors.primary,
    background: AppColors.primarySoft,
    tag: 'Pre-booking (scheduled)',
    title: title,
    description: description,
    onTap: onTap,
  );
}

/// Passenger "Search" tab: pick Instant booking or Pre-booking before searching.
class BookingModeScreen extends StatelessWidget {
  /// Called after an instant request was sent (the home screen then opens "My rides").
  final VoidCallback? onRequested;

  const BookingModeScreen({super.key, this.onRequested});

  Future<void> _openInstant(BuildContext context) async {
    final requested = await Navigator.push<bool>(
      context,
      MaterialPageRoute(builder: (_) => const InstantRideScreen()),
    );
    if (requested == true) onRequested?.call();
  }

  void _openScheduled(BuildContext context) {
    Navigator.push(
      context,
      MaterialPageRoute(builder: (_) => const SearchTripsScreen()),
    );
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        title: const Text('Book a ride', style: TextStyle(fontWeight: FontWeight.w700)),
      ),
      body: ListView(
        padding: const EdgeInsets.all(AppSpacing.xl),
        children: [
          const Text('How do you want to ride?', style: AppText.heading),
          const SizedBox(height: 6),
          const Text('Choose a booking mode.', style: AppText.subtitle),
          const SizedBox(height: AppSpacing.lg),
          _instantCard(
            title: 'Ride now',
            description:
                'Drivers leaving now near your GPS location. See ETA, distance, vehicle and rating, then request with one tap.',
            onTap: () => _openInstant(context),
          ),
          const SizedBox(height: AppSpacing.md),
          _scheduledCard(
            title: 'Reserve a scheduled trip',
            description:
                'Choose the day, time and your pickup point, and request a seat on a trip a driver published in advance.',
            onTap: () => _openScheduled(context),
          ),
        ],
      ),
    );
  }
}

/// Shown after login to Birzeit students who have no weekly timetable yet, instead of opening
/// the timetable directly: Instant ride now, or Pre-booking with the (existing) weekly timetable.
class RideModeStartScreen extends StatelessWidget {
  final bool driver;
  final VoidCallback onInstant;
  final VoidCallback onScheduled;
  final VoidCallback onSkip;
  final VoidCallback? onLogout;

  const RideModeStartScreen({
    super.key,
    required this.driver,
    required this.onInstant,
    required this.onScheduled,
    required this.onSkip,
    this.onLogout,
  });

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        title: const Text('BNS Ride', style: TextStyle(fontWeight: FontWeight.w800)),
        actions: [
          if (onLogout != null)
            IconButton(onPressed: onLogout, icon: const Icon(Icons.logout), tooltip: 'Log out'),
        ],
      ),
      body: ListView(
        padding: const EdgeInsets.all(AppSpacing.xl),
        children: [
          Text(driver ? 'How do you want to drive?' : 'How do you want to ride?', style: AppText.heading),
          const SizedBox(height: 6),
          const Text('Choose a booking mode. You can switch any time.', style: AppText.subtitle),
          const SizedBox(height: AppSpacing.lg),
          _instantCard(
            title: driver ? 'Go online now' : 'Ride now',
            description: driver
                ? 'Leave now and be visible to nearby passengers right away. Your live location is shared while the trip is open.'
                : 'Find drivers leaving now near you, with ETA, vehicle and rating, and request a seat in one tap.',
            onTap: onInstant,
          ),
          const SizedBox(height: AppSpacing.md),
          _scheduledCard(
            title: 'Weekly timetable',
            description: driver
                ? 'Add your lectures once and offer rides at your usual times every week.'
                : 'Add your lectures once and get matched with rides at your usual times every week.',
            onTap: onScheduled,
          ),
          const SizedBox(height: AppSpacing.lg),
          Center(
            child: TextButton(
              onPressed: onSkip,
              child: const Text('Not now, open the home screen'),
            ),
          ),
        ],
      ),
    );
  }
}

/// Driver: which kind of trip to publish (opens before the create-trip form).
Future<String?> chooseTripType(BuildContext context) {
  return showModalBottomSheet<String>(
    context: context,
    showDragHandle: true,
    backgroundColor: AppColors.background,
    builder: (ctx) => SafeArea(
      child: Padding(
        padding: const EdgeInsets.fromLTRB(AppSpacing.xl, 0, AppSpacing.xl, AppSpacing.xl),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            const Text('New trip', style: AppText.heading),
            const SizedBox(height: AppSpacing.md),
            _instantCard(
              title: 'Instant trip (leave now)',
              description: 'Visible to nearby passengers immediately, from your current location.',
              onTap: () => Navigator.pop(ctx, 'INSTANT'),
            ),
            const SizedBox(height: AppSpacing.md),
            _scheduledCard(
              title: 'Scheduled trip',
              description: 'Publish a trip for a later day and time so passengers can book in advance.',
              onTap: () => Navigator.pop(ctx, 'SCHEDULED'),
            ),
          ],
        ),
      ),
    ),
  );
}
