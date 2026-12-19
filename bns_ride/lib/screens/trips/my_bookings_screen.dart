import 'package:flutter/material.dart';
import '../../core/theme/app_colors.dart';
import '../../core/widgets/message_banner.dart';
import '../../core/widgets/trip_card.dart';
import '../../models/booking.dart';
import '../../services/api_service.dart';
import '../../services/session_service.dart';
import '../auth/login_screen.dart';
import '../../core/widgets/link_row.dart';
import '../rating/rate_trip_screen.dart';
import '../chat/chat_screen.dart';
import '../maps/live_tracking_screen.dart';

class MyBookingsScreen extends StatefulWidget {
  const MyBookingsScreen({super.key});

  @override
  State<MyBookingsScreen> createState() => _MyBookingsScreenState();
}

class _MyBookingsScreenState extends State<MyBookingsScreen> {
  List<Booking> _bookings = [];
  bool _loading = true;
  int? _busyId;
  String? _error;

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
      final list = await ApiService.myBookings();
      if (!mounted) return;
      setState(() => _bookings = list);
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

  bool _canCancel(Booking b) {
    return (b.status == 'PENDING' || b.status == 'CONFIRMED') &&
        b.trip.departureTime.isAfter(DateTime.now());
  }

  Future<void> _cancel(Booking b) async {
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: const Text('Cancel this booking?'),
        content: Text(
          b.status == 'CONFIRMED'
              ? 'Your seat will be released for other passengers.'
              : 'Your request to the driver will be withdrawn.',
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(ctx, false),
            child: const Text('Keep booking'),
          ),
          TextButton(
            onPressed: () => Navigator.pop(ctx, true),
            child: const Text(
              'Cancel booking',
              style: TextStyle(color: AppColors.error),
            ),
          ),
        ],
      ),
    );
    if (confirmed != true) return;

    setState(() => _busyId = b.id);
    try {
      await ApiService.cancelBooking(b.id);
      if (!mounted) return;
      ScaffoldMessenger.of(
        context,
      ).showSnackBar(const SnackBar(content: Text('Booking cancelled')));
      await _load();
    } on ApiException catch (e) {
      if (e.statusCode == 401) {
        await _goToLogin();
        return;
      }
      if (mounted) {
        ScaffoldMessenger.of(
          context,
        ).showSnackBar(SnackBar(content: Text(e.message)));
        await _load();
      }
    } catch (_) {
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(
            content: Text('Cannot reach the server. Is it running?'),
          ),
        );
      }
    } finally {
      if (mounted) setState(() => _busyId = null);
    }
  }

  Widget? _footer(Booking b) {
    if (b.status != 'CONFIRMED') return null;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        // Google Maps (added): follow the driver live while the trip is active
        if (b.trip.isTrackable) ...[
          InkWell(
            onTap: () => Navigator.push(
              context,
              MaterialPageRoute(
                builder: (_) => LiveTrackingScreen(
                  tripId: b.trip.id,
                  title: '${b.trip.fromLocation} to ${b.trip.toLocation}',
                ),
              ),
            ),
            child: const LinkRow(
              icon: Icons.my_location_rounded,
              label: 'Track driver live',
            ),
          ),
          const SizedBox(height: 12),
        ],
        InkWell(
          onTap: () => Navigator.push(
            context,
            MaterialPageRoute(
              builder: (_) => ChatScreen(
                bookingId: b.id,
                partnerName: b.trip.driverName,
                partnerIsPassenger: false,
              ),
            ),
          ),
          child: const LinkRow(
            icon: Icons.chat_bubble_outline_rounded,
            label: 'Message driver',
          ),
        ),
        if (b.trip.status == 'COMPLETED') ...[
          const SizedBox(height: 12),
          InkWell(
            onTap: () => Navigator.push(
              context,
              MaterialPageRoute(
                builder: (_) => RateTripScreen(
                  tripId: b.trip.id,
                  routeLabel: '${b.trip.fromLocation} to ${b.trip.toLocation}',
                ),
              ),
            ),
            child: const LinkRow(
              icon: Icons.star_outline_rounded,
              label: 'Rate your ride',
            ),
          ),
        ],
      ],
    );
  }

  Widget _item(Booking b) {
    final label = switch (b.status) {
      'CONFIRMED' => 'Confirmed',
      'REJECTED' => 'Rejected',
      'CANCELLED' => 'Cancelled',
      _ => 'Pending',
    };
    final chipBg = switch (b.status) {
      'CONFIRMED' => AppColors.successBg,
      'REJECTED' => AppColors.errorBg,
      'CANCELLED' => AppColors.field,
      _ => const Color(0xFFFFF4E0),
    };
    final chipFg = switch (b.status) {
      'CONFIRMED' => AppColors.green,
      'REJECTED' => AppColors.error,
      'CANCELLED' => AppColors.textMuted,
      _ => const Color(0xFFB26A00),
    };
    final busy = _busyId == b.id;

    return Padding(
      padding: const EdgeInsets.only(bottom: 14),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          if (b.meeting != null) Text(b.meeting!),
          TripCard(trip: b.trip, showDriver: true, footer: _footer(b)),
          const SizedBox(height: 8),
          Row(
            children: [
              const Icon(
                Icons.person_outline_rounded,
                size: 18,
                color: AppColors.textMuted,
              ),
              const SizedBox(width: 6),
              Expanded(
                child: Text(
                  b.trip.driverName,
                  overflow: TextOverflow.ellipsis,
                  style: const TextStyle(
                    color: AppColors.textMuted,
                    fontWeight: FontWeight.w600,
                  ),
                ),
              ),
              Container(
                padding: const EdgeInsets.symmetric(
                  horizontal: 10,
                  vertical: 4,
                ),
                decoration: BoxDecoration(
                  color: chipBg,
                  borderRadius: BorderRadius.circular(20),
                ),
                child: Text(
                  label,
                  style: TextStyle(
                    color: chipFg,
                    fontSize: 12,
                    fontWeight: FontWeight.w700,
                  ),
                ),
              ),
            ],
          ),
          if (_canCancel(b))
            Align(
              alignment: Alignment.centerRight,
              child: TextButton.icon(
                onPressed: _busyId != null ? null : () => _cancel(b),
                icon: busy
                    ? const SizedBox(
                        width: 16,
                        height: 16,
                        child: CircularProgressIndicator(strokeWidth: 2),
                      )
                    : const Icon(Icons.cancel_outlined, size: 18),
                label: const Text('Cancel booking'),
                style: TextButton.styleFrom(foregroundColor: AppColors.error),
              ),
            ),
        ],
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        title: const Text(
          'My bookings',
          style: TextStyle(fontWeight: FontWeight.w700),
        ),
      ),
      body: RefreshIndicator(
        onRefresh: _load,
        child: ListView(
          physics: const AlwaysScrollableScrollPhysics(),
          padding: const EdgeInsets.all(20),
          children: [
            if (_error != null) MessageBanner(message: _error!),
            if (_loading && _bookings.isEmpty)
              const Padding(
                padding: EdgeInsets.symmetric(vertical: 32),
                child: Center(child: CircularProgressIndicator()),
              )
            else if (_bookings.isEmpty && _error == null)
              const Padding(
                padding: EdgeInsets.symmetric(vertical: 32),
                child: Center(
                  child: Text(
                    'No bookings yet',
                    style: TextStyle(
                      color: AppColors.textMuted,
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                ),
              )
            else
              ..._bookings.map(_item),
          ],
        ),
      ),
    );
  }
}

