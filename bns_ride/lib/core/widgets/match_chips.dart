import 'package:flutter/material.dart';
import '../../models/maps_models.dart';
import '../utils/format.dart';
import '../utils/geo.dart';
import 'status_chip.dart';

/// Road distance / time facts for one ride option (added for Google Maps).
class MatchChips extends StatelessWidget {
  final MatchInfo match;
  final bool instant;

  const MatchChips({super.key, required this.match, this.instant = false});

  @override
  Widget build(BuildContext context) {
    final pickup = match.estimatedPickupTime;
    final detour = match.detourSeconds;
    final offset = match.routeOffsetMeters;
    final toPickup = match.driverToPickupSeconds;
    return Wrap(
      spacing: 6,
      runSpacing: 6,
      children: [
        StatusChip(
          label: '${(match.score * 100).round()}% match',
          kind: ChipKind.success,
          icon: Icons.auto_awesome_outlined,
        ),
        if (instant && toPickup != null && toPickup > 0)
          StatusChip(
            label: 'Driver ${formatDuration(toPickup)} away · ${formatDistance(match.driverToPickupMeters)}',
            icon: Icons.directions_car_outlined,
            kind: ChipKind.info,
          ),
        if (pickup != null)
          StatusChip(
            label: 'Pickup ~${two(pickup.hour)}:${two(pickup.minute)}',
            icon: Icons.schedule_rounded,
          ),
        if (detour != null)
          StatusChip(
            label: detour < 60 ? 'No detour' : 'Detour +${formatDuration(detour)}',
            icon: Icons.alt_route_rounded,
          ),
        if (offset != null && offset > 50)
          StatusChip(
            label: '${formatDistance(offset)} from route',
            icon: Icons.place_outlined,
          ),
        if (match.estimated)
          const StatusChip(label: 'Approximate', kind: ChipKind.warning),
      ],
    );
  }
}
