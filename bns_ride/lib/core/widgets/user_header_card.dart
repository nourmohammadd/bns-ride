import 'package:flutter/material.dart';
import '../theme/app_colors.dart';
import '../theme/app_text.dart';
import 'app_card.dart';
import 'status_chip.dart';

class UserHeaderCard extends StatelessWidget {
  final String fullName;
  final String roleLabel;
  final String greeting;

  const UserHeaderCard({
    super.key,
    required this.fullName,
    required this.roleLabel,
    this.greeting = 'Welcome back',
  });

  @override
  Widget build(BuildContext context) {
    final initial = fullName.isNotEmpty ? fullName[0].toUpperCase() : '?';

    return AppCard(
      child: Row(
        children: [
          CircleAvatar(
            radius: 28,
            backgroundColor: AppColors.infoBg,
            child: Text(
              initial,
              style: const TextStyle(
                fontSize: 22,
                fontWeight: FontWeight.w800,
                color: AppColors.primary,
              ),
            ),
          ),
          const SizedBox(width: 14),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(greeting, style: AppText.caption),
                const SizedBox(height: 2),
                Text(
                  fullName,
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: AppText.heading,
                ),
                const SizedBox(height: 8),
                StatusChip(label: roleLabel, kind: ChipKind.success),
              ],
            ),
          ),
        ],
      ),
    );
  }
}
