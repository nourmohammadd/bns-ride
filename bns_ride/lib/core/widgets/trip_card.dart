import 'package:flutter/material.dart';
import '../../models/trip.dart';
import '../theme/app_colors.dart';
import '../theme/app_spacing.dart';
import '../theme/app_text.dart';
import '../utils/format.dart';
import '../utils/geo.dart';
import 'app_card.dart';
import 'status_chip.dart';
import 'rating_badge.dart';

class TripCard extends StatelessWidget {
  final Trip trip;
  final bool showDriver;
  final Widget? footer;
  final VoidCallback? onTap;

  const TripCard({
    super.key,
    required this.trip,
    this.showDriver = false,
    this.footer,
    this.onTap,
  });

  Widget _stop(Color color, String text) {
    return Row(
      children: [
        Container(
          width: 10,
          height: 10,
          decoration: BoxDecoration(color: color, shape: BoxShape.circle),
        ),
        const SizedBox(width: 12),
        Expanded(
          child: Text(
            text,
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: AppText.cardTitle,
          ),
        ),
      ],
    );
  }

  @override
  Widget build(BuildContext context) {
    final statusLabel = switch (trip.status) {
      'OPEN' => 'Open',
      'FULL' => 'Full',
      'IN_PROGRESS' => 'In progress',
      'COMPLETED' => 'Completed',
      'CANCELLED' => 'Cancelled',
      'EXPIRED' => 'Expired',
      _ => trip.status,
    };
    final statusKind = switch (trip.status) {
      'OPEN' => ChipKind.success,
      'FULL' => ChipKind.warning,
      'IN_PROGRESS' => ChipKind.info,
      _ => ChipKind.neutral,
    };

    return AppCard(
      onTap: onTap,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              const Icon(
                Icons.schedule_rounded,
                size: 16,
                color: AppColors.primary,
              ),
              const SizedBox(width: 6),
              Expanded(
                child: Text(
                  'Departs ${formatTripTime(trip.departureTime)}',
                  style: const TextStyle(
                    color: AppColors.primary,
                    fontWeight: FontWeight.w700,
                    fontSize: 13.5,
                  ),
                ),
              ),
              if (trip.femaleOnly)
                const StatusChip(
                  label: 'Female only',
                  kind: ChipKind.pink,
                  icon: Icons.female_rounded,
                ),
              // Google Maps (added)
              if (trip.isInstant) ...[
                const SizedBox(width: 6),
                const StatusChip(
                  label: 'Instant',
                  kind: ChipKind.gold,
                  icon: Icons.bolt_rounded,
                ),
              ],
            ],
          ),
          const SizedBox(height: AppSpacing.lg),
          _stop(AppColors.primary, trip.fromLocation),
          Container(
            margin: const EdgeInsets.only(left: 4),
            width: 2,
            height: 14,
            color: AppColors.border,
          ),
          _stop(AppColors.green, trip.toLocation),
          const SizedBox(height: AppSpacing.lg),
          Wrap(
            spacing: 8,
            runSpacing: 8,
            children: [
              StatusChip(
                label: '${trip.availableSeats} / ${trip.totalSeats} seats',
                icon: Icons.event_seat_outlined,
              ),
              StatusChip(label: statusLabel, kind: statusKind),
              StatusChip(
                label: trip.isToUniversity
                    ? 'To university'
                    : 'From university',
                kind: ChipKind.info,
              ),
              if (trip.universityName != null)
                StatusChip(
                  label: trip.universityName!,
                  icon: Icons.school_outlined,
                ),
              // Google Maps (added): planned road distance and time
              if (trip.routeDistanceMeters != null && trip.routeDurationSeconds != null)
                StatusChip(
                  label: '${formatDistance(trip.routeDistanceMeters)} · ${formatDuration(trip.routeDurationSeconds)}',
                  icon: Icons.route_outlined,
                ),
            ],
          ),
          if (showDriver) ...[
            const Padding(
              padding: EdgeInsets.symmetric(vertical: AppSpacing.md),
              child: Divider(),
            ),
            Row(
              children: [
                CircleAvatar(
                  radius: 14,
                  backgroundColor: AppColors.infoBg,
                  child: Text(
                    trip.driverName.isNotEmpty
                        ? trip.driverName[0].toUpperCase()
                        : '?',
                    style: const TextStyle(
                      color: AppColors.primary,
                      fontWeight: FontWeight.w800,
                      fontSize: 13,
                    ),
                  ),
                ),
                const SizedBox(width: 10),
                Expanded(
                  child: Text(
                    trip.driverName,
                    overflow: TextOverflow.ellipsis,
                    style: AppText.body,
                  ),
                ),
                const SizedBox(width: 8),
                RatingBadge(
                  rating: trip.driverRating,
                  count: trip.driverRatingCount,
                ),
              ],
            ),
          ],
          if (footer != null) ...[
            const SizedBox(height: AppSpacing.md),
            footer!,
          ],
        ],
      ),
    );
  }
}
