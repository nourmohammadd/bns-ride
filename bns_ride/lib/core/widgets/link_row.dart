import 'package:flutter/material.dart';
import '../theme/app_colors.dart';

class LinkRow extends StatelessWidget {
  final IconData icon;
  final String label;

  const LinkRow({super.key, required this.icon, required this.label});

  @override
  Widget build(BuildContext context) {
    return Row(
      children: [
        Icon(icon, size: 18, color: AppColors.primary),
        const SizedBox(width: 8),
        Expanded(
          child: Text(
            label,
            style: const TextStyle(
              color: AppColors.primary,
              fontWeight: FontWeight.w700,
            ),
          ),
        ),
        const Icon(Icons.chevron_right_rounded, color: AppColors.primary),
      ],
    );
  }
}
