import 'package:flutter/material.dart';
import 'core/theme/app_colors.dart';
import 'core/theme/app_theme.dart';
import 'screens/auth/login_screen.dart';
import 'screens/home/home_screen.dart';
import 'services/session_service.dart';

void main() {
  WidgetsFlutterBinding.ensureInitialized();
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
      home: const StartupGate(),
    );
  }
}

class StartupGate extends StatefulWidget {
  const StartupGate({super.key});

  @override
  State<StartupGate> createState() => _StartupGateState();
}

class _StartupGateState extends State<StartupGate> {
  late final Future<Session?> _session = SessionService.load();

  @override
  Widget build(BuildContext context) {
    return FutureBuilder<Session?>(
      future: _session,
      builder: (context, snapshot) {
        if (snapshot.connectionState != ConnectionState.done) {
          return const Scaffold(
            backgroundColor: AppColors.primary,
            body: Center(child: CircularProgressIndicator(color: Colors.white)),
          );
        }
        final session = snapshot.data;
        if (session != null) {
          return HomeScreen(fullName: session.fullName, role: session.role);
        }
        return const LoginScreen();
      },
    );
  }
}
