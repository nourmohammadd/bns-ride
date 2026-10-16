import 'package:flutter/material.dart';
import '../../models/trip.dart';
import '../theme/app_colors.dart';
import '../utils/format.dart';

class TripCard extends StatelessWidget {
  final Trip trip;

  const TripCard({super.key, required this.trip});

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
            style: const TextStyle(
              fontWeight: FontWeight.w700,
              color: AppColors.textDark,
              fontSize: 15,
            ),
          ),
        ),
      ],
    );
  }

  Widget _chip(String text) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
      decoration: BoxDecoration(
        color: AppColors.field,
        borderRadius: BorderRadius.circular(20),
      ),
      child: Text(
        text,
        style: const TextStyle(
          fontSize: 12,
          fontWeight: FontWeight.w600,
          color: AppColors.textDark,
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: Colors.white,
        borderRadius: BorderRadius.circular(16),
        border: Border.all(color: AppColors.border),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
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
                Container(
                  padding: const EdgeInsets.symmetric(
                    horizontal: 10,
                    vertical: 4,
                  ),
                  decoration: BoxDecoration(
                    color: const Color(0xFFFCE4EC),
                    borderRadius: BorderRadius.circular(20),
                  ),
                  child: const Text(
                    'Female only',
                    style: TextStyle(
                      color: Color(0xFFC2185B),
                      fontSize: 11.5,
                      fontWeight: FontWeight.w700,
                    ),
                  ),
                ),
            ],
          ),
          const SizedBox(height: 14),
          _stop(AppColors.primary, trip.fromLocation),
          Container(
            margin: const EdgeInsets.only(left: 4),
            width: 2,
            height: 14,
            color: AppColors.border,
          ),
          _stop(AppColors.green, trip.toLocation),
          const SizedBox(height: 14),
          Row(
            children: [
              _chip('${trip.availableSeats} / ${trip.totalSeats} seats'),
              const SizedBox(width: 8),
              _chip(switch (trip.status) {
                'OPEN' => 'Open',
                'FULL' => 'Full',
                'CANCELLED' => 'Cancelled',
                _ => trip.status,
              }),
              if (trip.universityName != null) ...[
                const SizedBox(width: 8),
                Flexible(child: _chip(trip.universityName!)),
              ],
            ],
          ),
        ],
      ),
    );
  }
}
