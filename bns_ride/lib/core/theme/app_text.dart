import 'package:flutter/material.dart';
import 'app_colors.dart';

class AppText {
  static const fieldLabel = TextStyle(
    fontSize: 11,
    fontWeight: FontWeight.w700,
    letterSpacing: 1.1,
    color: AppColors.textMuted,
  );

  static const title = TextStyle(
    fontSize: 28,
    fontWeight: FontWeight.w800,
    letterSpacing: -0.6,
    height: 1.15,
    color: AppColors.textDark,
  );

  static const subtitle = TextStyle(
    fontSize: 14.5,
    color: AppColors.textMuted,
    height: 1.45,
  );

  static const heading = TextStyle(
    fontSize: 20,
    fontWeight: FontWeight.w800,
    letterSpacing: -0.3,
    color: AppColors.textDark,
  );

  static const cardTitle = TextStyle(
    fontSize: 15.5,
    fontWeight: FontWeight.w700,
    letterSpacing: -0.1,
    color: AppColors.textDark,
  );

  static const body = TextStyle(
    fontSize: 14.5,
    color: AppColors.textDark,
    height: 1.45,
  );

  static const caption = TextStyle(fontSize: 12.5, color: AppColors.textMuted);
}
