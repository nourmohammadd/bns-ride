import 'package:flutter/material.dart';
import 'app_colors.dart';

class AppText {
  static const fieldLabel = TextStyle(
    fontSize: 11.5,
    fontWeight: FontWeight.w700,
    letterSpacing: 0.8,
    color: AppColors.primary,
  );

  static const title = TextStyle(
    fontSize: 24,
    fontWeight: FontWeight.w800,
    color: AppColors.textDark,
  );

  static const subtitle = TextStyle(
    fontSize: 14,
    color: AppColors.textMuted,
    height: 1.4,
  );
}
