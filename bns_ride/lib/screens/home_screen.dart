import 'package:flutter/material.dart';

class HomeScreen extends StatelessWidget {
  final String fullName;
  final String role;

  const HomeScreen({super.key, required this.fullName, required this.role});

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('BNS Ride')),
      body: Center(
        child: Text(
          'Welcome $fullName\nRole: $role',
          textAlign: TextAlign.center,
          style: const TextStyle(fontSize: 22),
        ),
      ),
    );
  }
}
