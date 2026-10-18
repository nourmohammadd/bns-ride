import 'package:flutter/material.dart';
import '../../core/theme/app_colors.dart';
import '../../core/theme/app_spacing.dart';
import '../../core/theme/app_text.dart';
import '../../core/utils/format.dart';
import '../../core/widgets/app_card.dart';
import '../../core/widgets/empty_state.dart';
import '../../core/widgets/message_banner.dart';
import '../../models/app_notification.dart';
import '../../services/api_service.dart';
import '../../services/session_service.dart';
import '../auth/login_screen.dart';

class NotificationsScreen extends StatefulWidget {
  const NotificationsScreen({super.key});

  @override
  State<NotificationsScreen> createState() => _NotificationsScreenState();
}

class _NotificationsScreenState extends State<NotificationsScreen> {
  List<AppNotification> _items = [];
  bool _loading = true;
  String? _error;

  bool get _hasUnread => _items.any((n) => !n.read);

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _goToLogin() async {
    await SessionService.clear();
    if (!mounted) return;
    Navigator.pushAndRemoveUntil(
      context,
      MaterialPageRoute(builder: (_) => const LoginScreen()),
      (route) => false,
    );
  }

  Future<void> _load() async {
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      final list = await ApiService.notifications();
      if (!mounted) return;
      setState(() => _items = list);
    } on ApiException catch (e) {
      if (e.statusCode == 401) {
        await _goToLogin();
        return;
      }
      if (mounted) setState(() => _error = e.message);
    } catch (_) {
      if (mounted) {
        setState(() => _error = 'Cannot reach the server. Is it running?');
      }
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  Future<void> _markAll() async {
    try {
      await ApiService.markAllNotificationsRead();
      if (!mounted) return;
      setState(() => _items = _items.map((n) => n.asRead()).toList());
    } catch (_) {}
  }

  Future<void> _tap(AppNotification n) async {
    if (n.read) return;
    setState(() {
      _items = _items.map((x) => x.id == n.id ? x.asRead() : x).toList();
    });
    try {
      await ApiService.markNotificationRead(n.id);
    } catch (_) {}
  }

  String _ago(DateTime t) {
    final d = DateTime.now().difference(t);
    if (d.inSeconds < 60) return 'Just now';
    if (d.inMinutes < 60) return '${d.inMinutes} min ago';
    if (d.inHours < 24) return '${d.inHours} h ago';
    if (d.inDays < 7) return '${d.inDays} d ago';
    return formatDate(t);
  }

  (IconData, Color, Color) _style(String type) {
    switch (type) {
      case 'REQUEST_ACCEPTED':
      case 'TRIP_COMPLETED':
        return (
          Icons.check_circle_outline_rounded,
          AppColors.green,
          AppColors.successBg,
        );
      case 'REQUEST_REJECTED':
      case 'TRIP_CANCELLED':
      case 'BOOKING_CANCELLED':
      case 'TRIP_EXPIRED':
        return (Icons.cancel_outlined, AppColors.error, AppColors.errorBg);
      case 'TRIP_STARTED':
        return (
          Icons.directions_car_filled_outlined,
          AppColors.primary,
          AppColors.infoBg,
        );
      default:
        return (
          Icons.notifications_active_outlined,
          AppColors.primary,
          AppColors.infoBg,
        );
    }
  }

  Widget _item(AppNotification n) {
    final (icon, fg, bg) = _style(n.type);
    return Padding(
      padding: const EdgeInsets.only(bottom: 10),
      child: AppCard(
        onTap: () => _tap(n),
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Container(
              width: 42,
              height: 42,
              decoration: BoxDecoration(
                color: bg,
                borderRadius: BorderRadius.circular(12),
              ),
              child: Icon(icon, color: fg, size: 22),
            ),
            const SizedBox(width: 12),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Row(
                    children: [
                      Expanded(
                        child: Text(
                          n.title,
                          style: TextStyle(
                            fontWeight: n.read
                                ? FontWeight.w600
                                : FontWeight.w800,
                            color: AppColors.textDark,
                            fontSize: 15,
                          ),
                        ),
                      ),
                      if (!n.read)
                        Container(
                          width: 9,
                          height: 9,
                          decoration: const BoxDecoration(
                            color: AppColors.primary,
                            shape: BoxShape.circle,
                          ),
                        ),
                    ],
                  ),
                  const SizedBox(height: 4),
                  Text(n.body, style: AppText.body),
                  const SizedBox(height: 6),
                  Text(_ago(n.createdAt), style: AppText.caption),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        title: const Text('Notifications'),
        actions: [
          if (_hasUnread)
            TextButton(
              onPressed: _markAll,
              child: const Text(
                'Mark all read',
                style: TextStyle(color: Colors.white),
              ),
            ),
        ],
      ),
      body: RefreshIndicator(
        onRefresh: _load,
        child: ListView(
          physics: const AlwaysScrollableScrollPhysics(),
          padding: const EdgeInsets.all(AppSpacing.xl),
          children: [
            if (_error != null) MessageBanner(message: _error!),
            if (_loading && _items.isEmpty)
              const Padding(
                padding: EdgeInsets.symmetric(vertical: 32),
                child: Center(child: CircularProgressIndicator()),
              )
            else if (_items.isEmpty && _error == null)
              const AppCard(
                padding: EdgeInsets.zero,
                child: EmptyState(
                  icon: Icons.notifications_none_rounded,
                  title: 'No notifications yet',
                  message:
                      'Updates about your trips and requests show up here.',
                ),
              )
            else
              ..._items.map(_item),
          ],
        ),
      ),
    );
  }
}
