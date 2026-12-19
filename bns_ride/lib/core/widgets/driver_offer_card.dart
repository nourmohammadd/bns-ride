import 'package:flutter/material.dart';
import '../../models/maps_models.dart';
import '../theme/app_colors.dart';
import '../theme/app_text.dart';
import '../utils/geo.dart';
import 'app_card.dart';
import 'status_chip.dart';

/// Colour names written on vehicle licences, mapped to a swatch for the little dot.
Color? vehicleColorSwatch(String? name) {
  if (name == null) return null;
  final n = name.trim().toLowerCase();
  const swatches = <String, Color>{
    'red': Color(0xFFC62828),
    'أحمر': Color(0xFFC62828),
    'white': Color(0xFFF5F5F5),
    'أبيض': Color(0xFFF5F5F5),
    'black': Color(0xFF212121),
    'أسود': Color(0xFF212121),
    'silver': Color(0xFFBDBDBD),
    'فضي': Color(0xFFBDBDBD),
    'grey': Color(0xFF8D8D8D),
    'gray': Color(0xFF8D8D8D),
    'رمادي': Color(0xFF8D8D8D),
    'blue': Color(0xFF1565C0),
    'أزرق': Color(0xFF1565C0),
    'navy': Color(0xFF1A237E),
    'green': Color(0xFF2E7D32),
    'أخضر': Color(0xFF2E7D32),
    'yellow': Color(0xFFF9A825),
    'أصفر': Color(0xFFF9A825),
    'orange': Color(0xFFEF6C00),
    'brown': Color(0xFF6D4C41),
    'beige': Color(0xFFD7C4A3),
    'gold': Color(0xFFC9A227),
  };
  for (final e in swatches.entries) {
    if (n.contains(e.key)) return e.value;
  }
  return null;
}

/// One nearby driver in Instant Booking (added): name, car, badges and rating on top,
/// then seats left, distance and ETA, and a single "Request ride" button, as in the
/// "Passenger Search" screen of the project presentation.
class DriverOfferCard extends StatelessWidget {
  final RideOption option;
  final bool busy;
  final bool enabled;
  final VoidCallback onRequest;

  const DriverOfferCard({
    super.key,
    required this.option,
    required this.onRequest,
    this.busy = false,
    this.enabled = true,
  });

  Widget _stat(String value, String label, {Color? color}) {
    return Expanded(
      child: Column(
        children: [
          Text(
            value,
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: TextStyle(
              fontSize: 16,
              fontWeight: FontWeight.w800,
              color: color ?? AppColors.textDark,
            ),
          ),
          const SizedBox(height: 2),
          Text(label, style: AppText.caption),
        ],
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final trip = option.trip;
    final match = option.match;
    final card = option.driver;
    final vehicle = card?.vehicle;
    final swatch = vehicleColorSwatch(vehicle?.color);
    final initial = trip.driverName.trim().isEmpty ? '?' : trip.driverName.trim()[0].toUpperCase();
    final rating = trip.driverRating;
    final eta = match?.driverToPickupSeconds;
    final detour = match?.detourSeconds;

    return AppCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              CircleAvatar(
                radius: 24,
                backgroundColor: card?.isFemale == true ? AppColors.pinkBg : AppColors.primarySoft,
                child: Text(
                  initial,
                  style: TextStyle(
                    fontWeight: FontWeight.w800,
                    color: card?.isFemale == true ? AppColors.pink : AppColors.primary,
                  ),
                ),
              ),
              const SizedBox(width: 12),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(trip.driverName, style: AppText.cardTitle),
                    const SizedBox(height: 2),
                    Text(
                      vehicle?.title ?? 'Vehicle details not available',
                      style: AppText.caption,
                    ),
                    const SizedBox(height: 6),
                    Wrap(
                      spacing: 6,
                      runSpacing: 6,
                      crossAxisAlignment: WrapCrossAlignment.center,
                      children: [
                        if (vehicle?.color != null)
                          Row(
                            mainAxisSize: MainAxisSize.min,
                            children: [
                              Container(
                                width: 10,
                                height: 10,
                                decoration: BoxDecoration(
                                  color: swatch ?? AppColors.field,
                                  shape: BoxShape.circle,
                                  border: Border.all(color: AppColors.border),
                                ),
                              ),
                              const SizedBox(width: 4),
                              Text(vehicle!.color!, style: AppText.caption),
                            ],
                          ),
                        if (card?.isFemale == true)
                          const StatusChip(label: 'Female', kind: ChipKind.pink),
                        if (trip.femaleOnly)
                          const StatusChip(label: 'Female only', kind: ChipKind.pink),
                        if (card?.verified == true)
                          const StatusChip(
                            label: 'Verified',
                            kind: ChipKind.success,
                            icon: Icons.verified_outlined,
                          ),
                        if (match != null && match.estimated)
                          const StatusChip(label: 'Approximate', kind: ChipKind.warning),
                      ],
                    ),
                  ],
                ),
              ),
              Row(
                mainAxisSize: MainAxisSize.min,
                children: [
                  const Icon(Icons.star_rounded, size: 18, color: AppColors.accent),
                  const SizedBox(width: 2),
                  Text(
                    rating == null ? 'New' : rating.toStringAsFixed(1),
                    style: const TextStyle(fontWeight: FontWeight.w800),
                  ),
                ],
              ),
            ],
          ),
          const SizedBox(height: 10),
          Text(
            '${trip.fromLocation} → ${trip.toLocation}',
            maxLines: 2,
            overflow: TextOverflow.ellipsis,
            style: AppText.caption,
          ),
          const Divider(height: 22),
          Row(
            children: [
              _stat('${trip.availableSeats}', 'Seats left', color: AppColors.green),
              _stat(formatDistance(match?.driverToPickupMeters), 'Distance'),
              _stat(eta == null ? '—' : '~${formatDuration(eta)}', 'ETA', color: AppColors.primary),
              _stat(detour == null || detour < 60 ? 'None' : '+${formatDuration(detour)}', 'Detour'),
            ],
          ),
          const SizedBox(height: 12),
          SizedBox(
            width: double.infinity,
            child: FilledButton.icon(
              onPressed: enabled && !busy ? onRequest : null,
              icon: busy
                  ? const SizedBox(
                      width: 16,
                      height: 16,
                      child: CircularProgressIndicator(strokeWidth: 2, color: Colors.white),
                    )
                  : const Icon(Icons.bolt_rounded),
              label: const Text('Request ride'),
            ),
          ),
        ],
      ),
    );
  }
}
