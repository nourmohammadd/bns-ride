import 'package:flutter/material.dart';
import '../theme/app_colors.dart';
import '../theme/app_text.dart';

class RatingBadge extends StatelessWidget {
  final double? rating;
  final int count;

  const RatingBadge({super.key, required this.rating, required this.count});

  @override
  Widget build(BuildContext context) {
    final hasAverage = rating != null;
    final text = hasAverage
        ? '${rating!.toStringAsFixed(1)} ($count)'
        : count == 0
        ? 'New'
        : '$count rating${count == 1 ? '' : 's'}';

    return Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        Icon(
          Icons.star_rounded,
          size: 16,
          color: hasAverage ? AppColors.warning : AppColors.textMuted,
        ),
        const SizedBox(width: 3),
        Text(
          text,
          style: AppText.caption.copyWith(fontWeight: FontWeight.w700),
        ),
      ],
    );
  }
}
