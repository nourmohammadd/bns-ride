import 'package:flutter/material.dart';
import '../../core/theme/app_colors.dart';
import '../../core/widgets/message_banner.dart';
import '../../core/widgets/rating_badge.dart';
import '../../core/widgets/trip_card.dart';
import '../../models/trip.dart';
import '../../models/trip_booking.dart';
import '../../services/api_service.dart';
import '../../services/session_service.dart';
import '../auth/login_screen.dart';
import '../rating/rate_trip_screen.dart';
import '../chat/chat_screen.dart';
import '../maps/trip_map_panel.dart';
import '../../services/location_service.dart';
import '../../services/location_share_service.dart';

class TripRequestsScreen extends StatefulWidget {
  final Trip trip;

  const TripRequestsScreen({super.key, required this.trip});

  @override
  State<TripRequestsScreen> createState() => _TripRequestsScreenState();
}

class _TripRequestsScreenState extends State<TripRequestsScreen> {
  late Trip _trip = widget.trip;
  List<TripBooking> _items = [];
  bool _loading = true;
  bool _acting = false;
  int? _busyId;
  String? _error;

  bool get _isOpen => _trip.status == 'OPEN' || _trip.status == 'FULL';
  bool get _inProgress => _trip.status == 'IN_PROGRESS';
  bool get _started => _inProgress || _trip.status == 'COMPLETED';

  bool get _canStart =>
      _isOpen &&
      !DateTime.now().isBefore(
        _trip.departureTime.subtract(const Duration(minutes: 30)),
      );

  bool get _canCancel => _isOpen && _trip.departureTime.isAfter(DateTime.now());

  @override
  void initState() {
    super.initState();
    _load();
    // Google Maps (added): resume live location sharing for a trip that is already moving
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted && _trip.isTrackable && !LocationShareService.instance.active) {
        _startSharing();
      }
    });
  }

  // Google Maps (added)
  Future<void> _startSharing() async {
    final problem = await LocationShareService.instance.start(_trip.id);
    if (problem != null && mounted) LocationService.showProblem(context, problem);
  }

  Future<void> _stopSharingIfThisTrip() async {
    if (LocationShareService.instance.isSharing(_trip.id)) {
      await LocationShareService.instance.stop();
    }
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

  void _snack(String text) {
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(text)));
  }

  Future<void> _load() async {
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      final list = await ApiService.tripBookings(_trip.id);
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

  // Runs an API action, shows errors as a snackbar, reloads the list after.
  Future<void> _run(Future<void> Function() action) async {
    try {
      await action();
    } on ApiException catch (e) {
      if (e.statusCode == 401) {
        await _goToLogin();
        return;
      }
      if (mounted) _snack(e.message);
    } catch (_) {
      if (mounted) _snack('Cannot reach the server. Is it running?');
    }
    if (mounted) await _load();
  }

  Future<bool> _confirm(
    String title,
    String body,
    String yes, {
    bool danger = false,
  }) async {
    final ok = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: Text(title),
        content: Text(body),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(ctx, false),
            child: const Text('Not now'),
          ),
          TextButton(
            onPressed: () => Navigator.pop(ctx, true),
            child: Text(
              yes,
              style: TextStyle(
                color: danger ? AppColors.error : AppColors.primary,
              ),
            ),
          ),
        ],
      ),
    );
    return ok == true;
  }

  Future<void> _decide(TripBooking b, bool accept) async {
    setState(() => _busyId = b.id);
    await _run(() async {
      if (accept) {
        await ApiService.acceptBooking(b.id);
      } else {
        await ApiService.rejectBooking(b.id);
      }
    });
    if (mounted) setState(() => _busyId = null);
  }

  Future<void> _start() async {
    final ok = await _confirm(
      'Start this trip?',
      'Pending requests will be declined and the trip will no longer be listed for new passengers.',
      'Start trip',
    );
    if (!ok) return;
    setState(() => _acting = true);
    await _run(() async {
      final t = await ApiService.startTrip(_trip.id);
      if (mounted) setState(() => _trip = t);
      // Google Maps (added): passengers can follow the trip from now on
      if (t.isTrackable) await _startSharing();
    });
    if (mounted) setState(() => _acting = false);
  }

  Future<void> _complete() async {
    final ok = await _confirm(
      'End this trip?',
      'Mark the trip as completed once everyone has arrived.',
      'End trip',
    );
    if (!ok) return;
    setState(() => _acting = true);
    await _run(() async {
      final t = await ApiService.completeTrip(_trip.id);
      if (mounted) setState(() => _trip = t);
      await _stopSharingIfThisTrip(); // added: tracking ends with the trip
    });
    if (mounted) setState(() => _acting = false);
  }

  Future<void> _mark(TripBooking b, String status) async {
    setState(() => _busyId = b.id);
    await _run(() => ApiService.setAttendance(b.id, status));
    if (mounted) setState(() => _busyId = null);
  }

  Future<void> _openChat(TripBooking b) async {
    await Navigator.push(
      context,
      MaterialPageRoute(
        builder: (_) => ChatScreen(
          bookingId: b.id,
          partnerName: b.passengerName,
          partnerIsPassenger: true,
        ),
      ),
    );
  }

  Future<void> _openRating() async {
    await Navigator.push(
      context,
      MaterialPageRoute(
        builder: (_) => RateTripScreen(
          tripId: _trip.id,
          routeLabel: '${_trip.fromLocation} to ${_trip.toLocation}',
        ),
      ),
    );
  }

  Future<void> _cancelTrip() async {
    final ok = await _confirm(
      'Cancel this trip?',
      'All pending and accepted requests for this trip will be marked as cancelled.',
      'Cancel trip',
      danger: true,
    );
    if (!ok) return;

    setState(() => _acting = true);
    try {
      await ApiService.cancelTrip(_trip.id);
      await _stopSharingIfThisTrip(); // added: tracking ends with the trip
      if (!mounted) return;
      _snack('Trip cancelled');
      Navigator.pop(context, true);
    } on ApiException catch (e) {
      if (e.statusCode == 401) {
        await _goToLogin();
        return;
      }
      if (mounted) _snack(e.message);
    } catch (_) {
      if (mounted) _snack('Cannot reach the server. Is it running?');
    } finally {
      if (mounted) setState(() => _acting = false);
    }
  }

  Widget _chip(String label, Color bg, Color fg) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
      decoration: BoxDecoration(
        color: bg,
        borderRadius: BorderRadius.circular(20),
      ),
      child: Text(
        label,
        style: TextStyle(color: fg, fontSize: 12, fontWeight: FontWeight.w700),
      ),
    );
  }

  Widget _statusChip(TripBooking b) {
    if (b.status == 'CONFIRMED' && b.attendance == 'PICKED_UP') {
      return _chip('Picked up', AppColors.successBg, AppColors.green);
    }
    if (b.status == 'CONFIRMED' && b.attendance == 'NO_SHOW') {
      return _chip('No-show', AppColors.errorBg, AppColors.error);
    }
    switch (b.status) {
      case 'CONFIRMED':
        return _chip('Accepted', AppColors.successBg, AppColors.green);
      case 'REJECTED':
        return _chip('Rejected', AppColors.errorBg, AppColors.error);
      case 'CANCELLED':
        return _chip('Cancelled', AppColors.field, AppColors.textMuted);
      default:
        return _chip(
          'Pending',
          const Color(0xFFFFF4E0),
          const Color(0xFFB26A00),
        );
    }
  }

  Widget _spinner() {
    return const SizedBox(
      width: 18,
      height: 18,
      child: CircularProgressIndicator(strokeWidth: 2, color: Colors.white),
    );
  }

  Widget _reputation(TripBooking b) {
    return Row(
      children: [
        RatingBadge(rating: b.passengerRating, count: b.passengerRatingCount),
        if (b.passengerNoShows > 0) ...[
          const SizedBox(width: 12),
          Text(
            '${b.passengerNoShows} no-show${b.passengerNoShows == 1 ? '' : 's'}',
            style: const TextStyle(
              color: AppColors.error,
              fontSize: 12,
              fontWeight: FontWeight.w600,
            ),
          ),
        ],
      ],
    );
  }

  Widget _requestItem(TripBooking b) {
    final busy = _busyId == b.id;
    final canMark = _started && b.status == 'CONFIRMED' && b.attendance == null;

    return Container(
      margin: const EdgeInsets.only(bottom: 12),
      padding: const EdgeInsets.all(14),
      decoration: BoxDecoration(
        color: Colors.white,
        borderRadius: BorderRadius.circular(16),
        border: Border.all(color: AppColors.border),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              const Icon(
                Icons.person_outline_rounded,
                color: AppColors.textMuted,
              ),
              const SizedBox(width: 8),
              Expanded(
                child: Text(
                  b.passengerName,
                  overflow: TextOverflow.ellipsis,
                  style: const TextStyle(
                    fontWeight: FontWeight.w700,
                    color: AppColors.textDark,
                    fontSize: 15,
                  ),
                ),
              ),
              _statusChip(b),
            ],
          ),
          const SizedBox(height: 6),
          Padding(
            padding: const EdgeInsets.only(left: 32),
            child: _reputation(b),
          ),
          if (b.meeting != null) Text(b.meeting!),
          if (b.status == 'CONFIRMED')
            Align(
              alignment: Alignment.centerLeft,
              child: TextButton.icon(
                onPressed: () => _openChat(b),
                icon: const Icon(Icons.chat_bubble_outline_rounded, size: 18),
                label: const Text('Message'),
              ),
            ),
          if (b.status == 'PENDING') ...[
            const SizedBox(height: 12),
            Row(
              children: [
                Expanded(
                  child: OutlinedButton(
                    onPressed: _busyId != null ? null : () => _decide(b, false),
                    child: const Text('Reject'),
                  ),
                ),
                const SizedBox(width: 10),
                Expanded(
                  child: FilledButton(
                    onPressed: _busyId != null ? null : () => _decide(b, true),
                    child: busy ? _spinner() : const Text('Accept'),
                  ),
                ),
              ],
            ),
          ],
          if (canMark) ...[
            const SizedBox(height: 12),
            Row(
              children: [
                Expanded(
                  child: OutlinedButton(
                    onPressed: _busyId != null
                        ? null
                        : () => _mark(b, 'NO_SHOW'),
                    child: const Text('No-show'),
                  ),
                ),
                const SizedBox(width: 10),
                Expanded(
                  child: FilledButton(
                    onPressed: _busyId != null
                        ? null
                        : () => _mark(b, 'PICKED_UP'),
                    child: busy ? _spinner() : const Text('Picked up'),
                  ),
                ),
              ],
            ),
          ],
        ],
      ),
    );
  }

  Widget _tripActions() {
    if (_inProgress) {
      return SizedBox(
        width: double.infinity,
        height: 50,
        child: FilledButton.icon(
          onPressed: _acting ? null : _complete,
          icon: const Icon(Icons.flag_rounded),
          label: Text(_acting ? 'Please wait...' : 'End trip'),
        ),
      );
    }
    if (_trip.status == 'COMPLETED') {
      final canRate = _items.any((b) => b.attendance == 'PICKED_UP');
      if (!canRate) {
        return const Text(
          'Mark the passengers who rode with you as "Picked up" to rate them.',
          style: TextStyle(color: AppColors.textMuted, fontSize: 12.5),
        );
      }
      return SizedBox(
        width: double.infinity,
        height: 50,
        child: FilledButton.icon(
          onPressed: _openRating,
          icon: const Icon(Icons.star_rounded),
          label: const Text('Rate passengers'),
        ),
      );
    }
    if (_isOpen) {
      return Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SizedBox(
            width: double.infinity,
            height: 50,
            child: FilledButton.icon(
              onPressed: (_acting || !_canStart) ? null : _start,
              icon: const Icon(Icons.play_arrow_rounded),
              label: const Text('Start trip'),
            ),
          ),
          if (!_canStart)
            const Padding(
              padding: EdgeInsets.only(top: 6),
              child: Text(
                'You can start the trip 30 minutes before departure.',
                style: TextStyle(color: AppColors.textMuted, fontSize: 12.5),
              ),
            ),
          if (_canCancel) ...[
            const SizedBox(height: 10),
            SizedBox(
              width: double.infinity,
              height: 50,
              child: OutlinedButton.icon(
                onPressed: _acting ? null : _cancelTrip,
                icon: const Icon(Icons.cancel_outlined),
                label: const Text('Cancel this trip'),
                style: OutlinedButton.styleFrom(
                  foregroundColor: AppColors.error,
                  side: const BorderSide(color: AppColors.error),
                ),
              ),
            ),
          ],
        ],
      );
    }
    return const SizedBox.shrink();
  }

  String? get _banner => switch (_trip.status) {
    'CANCELLED' => 'This trip was cancelled',
    'EXPIRED' => 'This trip expired because it was not started',
    'COMPLETED' => 'This trip is completed',
    'IN_PROGRESS' => 'Trip in progress',
    _ => null,
  };

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        title: const Text(
          'Trip requests',
          style: TextStyle(fontWeight: FontWeight.w700),
        ),
      ),
      body: RefreshIndicator(
        onRefresh: _load,
        child: ListView(
          physics: const AlwaysScrollableScrollPhysics(),
          padding: const EdgeInsets.all(20),
          children: [
            TripCard(trip: _trip),
            const SizedBox(height: 16),
            // Google Maps (added): route, pickups, pickup order, live sharing, smart matching
            TripMapPanel(trip: _trip, requests: _items, onChanged: _load),
            const SizedBox(height: 16),
            if (_banner != null) MessageBanner(message: _banner!),
            if (_error != null) MessageBanner(message: _error!),
            if (_loading && _items.isEmpty)
              const Padding(
                padding: EdgeInsets.symmetric(vertical: 32),
                child: Center(child: CircularProgressIndicator()),
              )
            else if (_items.isEmpty && _error == null)
              const Padding(
                padding: EdgeInsets.symmetric(vertical: 32),
                child: Center(
                  child: Text(
                    'No requests yet',
                    style: TextStyle(
                      color: AppColors.textMuted,
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                ),
              )
            else
              ..._items.map(_requestItem),
            const SizedBox(height: 12),
            _tripActions(),
          ],
        ),
      ),
    );
  }
}

