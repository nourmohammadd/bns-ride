import 'package:flutter/material.dart';
import '../../models/driver_verification.dart';
import '../theme/app_colors.dart';
import '../theme/app_text.dart';
import 'app_card.dart';

class VerificationBanner extends StatelessWidget {
  final VerificationSummary summary;
  final VoidCallback onTap;

  const VerificationBanner({
    super.key,
    required this.summary,
    required this.onTap,
  });

  @override
  Widget build(BuildContext context) {
    final soon = summary.soonestExpiryDays;
    final expiring = summary.canDrive && soon != null && soon <= 30;
    if (summary.canDrive && !expiring) return const SizedBox.shrink();

    final title = expiring ? 'A license expires soon' : 'Driver verification';
    final text = expiring
        ? 'One of your documents expires in $soon day${soon == 1 ? '' : 's'}. Upload the renewed one to keep offering trips.'
        : (summary.message ?? 'Upload your licenses to start offering trips.');
    final color = expiring ? AppColors.warning : AppColors.primary;
    final bg = expiring ? AppColors.warningBg : AppColors.infoBg;

    return AppCard(
      onTap: onTap,
      child: Row(
        children: [
          Container(
            width: 44,
            height: 44,
            decoration: BoxDecoration(
              color: bg,
              borderRadius: BorderRadius.circular(12),
            ),
            child: Icon(Icons.verified_user_outlined, color: color),
          ),
          const SizedBox(width: 12),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(title, style: AppText.cardTitle),
                const SizedBox(height: 2),
                Text(text, style: AppText.caption),
              ],
            ),
          ),
          const Icon(Icons.chevron_right_rounded, color: AppColors.textMuted),
        ],
      ),
    );
  }
}
