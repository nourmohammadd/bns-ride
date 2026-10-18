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

  static const heading = TextStyle(
    fontSize: 18,
    fontWeight: FontWeight.w800,
    color: AppColors.textDark,
  );

  static const cardTitle = TextStyle(
    fontSize: 15,
    fontWeight: FontWeight.w700,
    color: AppColors.textDark,
  );

  static const body = TextStyle(
    fontSize: 14.5,
    color: AppColors.textDark,
    height: 1.4,
  );

  static const caption = TextStyle(fontSize: 12, color: AppColors.textMuted);
}
