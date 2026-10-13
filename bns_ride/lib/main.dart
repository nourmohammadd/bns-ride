import 'package:flutter/material.dart';
import 'core/theme/app_theme.dart';
import 'screens/auth/login_screen.dart';

void main() {
  runApp(const BnsRideApp());
}

class BnsRideApp extends StatelessWidget {
  const BnsRideApp({super.key});

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: 'BNS Ride',
      debugShowCheckedModeBanner: false,
      theme: AppTheme.light,
      home: const LoginScreen(),
    );
  }
}
