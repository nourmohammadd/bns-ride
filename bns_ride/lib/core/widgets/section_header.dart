import 'package:flutter/material.dart';
import '../theme/app_spacing.dart';
import '../theme/app_text.dart';

class SectionHeader extends StatelessWidget {
  final String title;
  final Widget? trailing;

  const SectionHeader({super.key, required this.title, this.trailing});

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.only(bottom: AppSpacing.md),
      child: Row(
        children: [
          Expanded(child: Text(title.toUpperCase(), style: AppText.fieldLabel)),
          if (trailing != null) trailing!,
        ],
      ),
    );
  }
}
