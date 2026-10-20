import 'package:flutter/material.dart';
import '../theme/app_colors.dart';

enum ChipKind { success, warning, danger, neutral, info, pink, gold }

class StatusChip extends StatelessWidget {
  final String label;
  final ChipKind kind;
  final IconData? icon;

  const StatusChip({
    super.key,
    required this.label,
    this.kind = ChipKind.neutral,
    this.icon,
  });

  Color get _bg => switch (kind) {
    ChipKind.success => AppColors.successBg,
    ChipKind.warning => AppColors.warningBg,
    ChipKind.danger => AppColors.errorBg,
    ChipKind.info => AppColors.primarySoft,
    ChipKind.pink => AppColors.pinkBg,
    ChipKind.gold => AppColors.accentSoft,
    ChipKind.neutral => AppColors.field,
  };

  Color get _fg => switch (kind) {
    ChipKind.success => AppColors.green,
    ChipKind.warning => AppColors.warning,
    ChipKind.danger => AppColors.error,
    ChipKind.info => AppColors.primary,
    ChipKind.pink => AppColors.pink,
    ChipKind.gold => AppColors.accentDark,
    ChipKind.neutral => AppColors.textDark,
  };

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 11, vertical: 6),
      decoration: BoxDecoration(
        color: _bg,
        borderRadius: BorderRadius.circular(20),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          if (icon != null) ...[
            Icon(icon, size: 14, color: _fg),
            const SizedBox(width: 5),
          ],
          Flexible(
            child: Text(
              label,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: TextStyle(
                color: _fg,
                fontSize: 12,
                fontWeight: FontWeight.w700,
                letterSpacing: 0.1,
              ),
            ),
          ),
        ],
      ),
    );
  }
}
