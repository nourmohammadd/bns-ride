import 'package:flutter/material.dart';
import 'notification_bell.dart';

class BrandAppBar extends StatelessWidget implements PreferredSizeWidget {
  const BrandAppBar({super.key});

  @override
  Size get preferredSize => const Size.fromHeight(kToolbarHeight);

  @override
  Widget build(BuildContext context) {
    return AppBar(
      title: const Row(
        children: [
          Icon(Icons.directions_bus_rounded, size: 22),
          SizedBox(width: 8),
          Text('BNS Ride', style: TextStyle(fontWeight: FontWeight.w800)),
        ],
      ),
      actions: const [NotificationBell(), SizedBox(width: 4)],
    );
  }
}
