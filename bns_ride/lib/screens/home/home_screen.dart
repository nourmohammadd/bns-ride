import 'package:flutter/material.dart';
import '../../core/theme/app_colors.dart';
import '../../core/theme/app_text.dart';
import '../../core/widgets/message_banner.dart';
import '../../core/widgets/primary_button.dart';
import '../../core/widgets/trip_card.dart';
import '../../models/trip.dart';
import '../../services/api_service.dart';
import '../../services/session_service.dart';
import '../auth/login_screen.dart';
import '../trips/create_trip_screen.dart';
import '../trips/search_trips_screen.dart';
import '../trips/my_bookings_screen.dart';
import '../trips/trip_requests_screen.dart';

class HomeScreen extends StatefulWidget {
  final String fullName;
  final String role;

  const HomeScreen({super.key, required this.fullName, required this.role});

  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends State<HomeScreen> {
  List<Trip> _trips = [];
  bool _loading = false;
  String? _error;

  bool get _isDriver => widget.role == 'DRIVER';
  String get _roleLabel => _isDriver ? 'Driver' : 'Passenger';

  @override
  void initState() {
    super.initState();
    if (_isDriver) _loadTrips();
  }

  Future<void> _logout() async {
    await SessionService.clear();
    if (!mounted) return;
    Navigator.pushAndRemoveUntil(
      context,
      MaterialPageRoute(builder: (_) => const LoginScreen()),
      (route) => false,
    );
  }

  Future<void> _loadTrips() async {
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      final trips = await ApiService.myTrips();
      if (!mounted) return;
      setState(() => _trips = trips);
    } on ApiException catch (e) {
      if (e.statusCode == 401) {
        await _logout();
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

  Future<void> _openCreateTrip() async {
    final created = await Navigator.push<bool>(
      context,
      MaterialPageRoute(builder: (_) => const CreateTripScreen()),
    );
    if (created == true && mounted) {
      ScaffoldMessenger.of(
        context,
      ).showSnackBar(const SnackBar(content: Text('Trip published')));
      _loadTrips();
    }
  }

  Widget _profileCard() {
    final initial = widget.fullName.isNotEmpty
        ? widget.fullName[0].toUpperCase()
        : '?';

    return Container(
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: Colors.white,
        borderRadius: BorderRadius.circular(16),
        border: Border.all(color: AppColors.border),
      ),
      child: Row(
        children: [
          CircleAvatar(
            radius: 28,
            backgroundColor: AppColors.primary.withValues(alpha: 0.12),
            child: Text(
              initial,
              style: const TextStyle(
                fontSize: 22,
                fontWeight: FontWeight.w800,
                color: AppColors.primary,
              ),
            ),
          ),
          const SizedBox(width: 14),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                const Text(
                  'Welcome back',
                  style: TextStyle(color: AppColors.textMuted, fontSize: 12.5),
                ),
                const SizedBox(height: 2),
                Text(
                  widget.fullName,
                  style: const TextStyle(
                    fontSize: 18,
                    fontWeight: FontWeight.w800,
                    color: AppColors.textDark,
                  ),
                ),
                const SizedBox(height: 8),
                Container(
                  padding: const EdgeInsets.symmetric(
                    horizontal: 10,
                    vertical: 4,
                  ),
                  decoration: BoxDecoration(
                    color: AppColors.successBg,
                    borderRadius: BorderRadius.circular(20),
                  ),
                  child: Text(
                    _roleLabel,
                    style: const TextStyle(
                      color: AppColors.green,
                      fontSize: 12,
                      fontWeight: FontWeight.w700,
                    ),
                  ),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }

  Widget _emptyCard(IconData icon, String text) {
    return Container(
      width: double.infinity,
      padding: const EdgeInsets.symmetric(vertical: 36, horizontal: 20),
      decoration: BoxDecoration(
        color: Colors.white,
        borderRadius: BorderRadius.circular(16),
        border: Border.all(color: AppColors.border),
      ),
      child: Column(
        children: [
          Icon(icon, size: 40, color: AppColors.textMuted),
          const SizedBox(height: 12),
          Text(
            text,
            textAlign: TextAlign.center,
            style: const TextStyle(
              color: AppColors.textMuted,
              fontWeight: FontWeight.w600,
            ),
          ),
        ],
      ),
    );
  }

  List<Widget> _driverSection() {
    return [
      PrimaryButton(label: 'Create New Trip', onPressed: _openCreateTrip),
      const SizedBox(height: 24),
      const Text('MY TRIPS', style: AppText.fieldLabel),
      const SizedBox(height: 12),
      if (_error != null) MessageBanner(message: _error!),
      if (_loading && _trips.isEmpty)
        const Padding(
          padding: EdgeInsets.symmetric(vertical: 32),
          child: Center(child: CircularProgressIndicator()),
        )
      else if (_trips.isEmpty && _error == null)
        _emptyCard(
          Icons.route_rounded,
          'No trips yet.\nCreate your first trip to get started.',
        )
      else
        ..._trips.map(
          (t) => Padding(
            padding: const EdgeInsets.only(bottom: 12),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                TripCard(trip: t),
                Align(
                  alignment: Alignment.centerRight,
                  child: TextButton.icon(
                    onPressed: () async {
                      await Navigator.push(
                        context,
                        MaterialPageRoute(
                          builder: (_) => TripRequestsScreen(trip: t),
                        ),
                      );
                      if (mounted) _loadTrips();
                    },
                    icon: const Icon(Icons.people_outline_rounded, size: 18),
                    label: const Text('View requests'),
                  ),
                ),
              ],
            ),
          ),
        ),
    ];
  }

  List<Widget> _passengerSection() {
    return [
      PrimaryButton(
        label: 'Find a Trip',
        onPressed: () => Navigator.push(
          context,
          MaterialPageRoute(builder: (_) => const SearchTripsScreen()),
        ),
      ),
      const SizedBox(height: 12),
      SizedBox(
        width: double.infinity,
        height: 52,
        child: OutlinedButton.icon(
          onPressed: () => Navigator.push(
            context,
            MaterialPageRoute(builder: (_) => const MyBookingsScreen()),
          ),
          icon: const Icon(Icons.confirmation_number_outlined),
          label: const Text('My Bookings'),
        ),
      ),
    ];
  }

  @override
  Widget build(BuildContext context) {
    final content = ListView(
      physics: const AlwaysScrollableScrollPhysics(),
      padding: const EdgeInsets.all(20),
      children: [
        _profileCard(),
        const SizedBox(height: 16),
        if (_isDriver) ..._driverSection() else ..._passengerSection(),
      ],
    );

    return Scaffold(
      appBar: AppBar(
        title: const Row(
          children: [
            Icon(Icons.directions_bus_rounded, size: 22),
            SizedBox(width: 8),
            Text('BNS Ride', style: TextStyle(fontWeight: FontWeight.w800)),
          ],
        ),
        actions: [
          IconButton(
            tooltip: 'Log out',
            icon: const Icon(Icons.logout_rounded),
            onPressed: _logout,
          ),
        ],
      ),
      body: _isDriver
          ? RefreshIndicator(onRefresh: _loadTrips, child: content)
          : content,
    );
  }
}
