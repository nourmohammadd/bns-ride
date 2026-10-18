import 'package:flutter/material.dart';
import '../../services/api_service.dart';
import '../theme/app_colors.dart';

class UserAvatar extends StatelessWidget {
  final int? userId;
  final bool hasPhoto;
  final int version;
  final String name;
  final double size;

  const UserAvatar({
    super.key,
    required this.userId,
    required this.hasPhoto,
    required this.version,
    required this.name,
    this.size = 56,
  });

  @override
  Widget build(BuildContext context) {
    final initial = name.isNotEmpty ? name[0].toUpperCase() : '?';

    final fallback = Container(
      width: size,
      height: size,
      alignment: Alignment.center,
      color: AppColors.infoBg,
      child: Text(
        initial,
        style: TextStyle(
          fontSize: size * 0.4,
          fontWeight: FontWeight.w800,
          color: AppColors.primary,
        ),
      ),
    );

    return ClipOval(
      child: SizedBox(
        width: size,
        height: size,
        child: (hasPhoto && userId != null)
            ? Image.network(
                ApiService.photoUrl(userId!, version),
                headers: ApiService.authHeaders,
                fit: BoxFit.cover,
                errorBuilder: (_, __, ___) => fallback,
              )
            : fallback,
      ),
    );
  }
}
