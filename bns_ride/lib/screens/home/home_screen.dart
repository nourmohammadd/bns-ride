import '../commute/commute_screen.dart';
import 'package:flutter/material.dart';
import '../../models/trip.dart';
import '../../services/api_service.dart';
import '../../services/session_service.dart';
import '../auth/login_screen.dart';
import '../profile/profile_screen.dart';
import '../trips/create_trip_screen.dart';
import '../trips/my_bookings_screen.dart';
import '../trips/booking_mode_screen.dart';
import '../trips/trip_requests_screen.dart';
import 'driver_home_tab.dart';
import 'driver_trips_tab.dart';
import 'passenger_home_tab.dart';
import '../../services/push_service.dart';
import '../../models/driver_verification.dart';
import '../verification/verification_screen.dart';
import '../maps/instant_ride_screen.dart';

class HomeScreen extends StatefulWidget {
  final String fullName;
  final String role;

  const HomeScreen({super.key, required this.fullName, required this.role});

  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends State<HomeScreen> {
  int _index = 0;
  int _epoch = 0;

  Map<String,dynamic>? _commute;
  String? _commuteError;
  // added: the start screen offers Instant or Pre-booking instead of forcing the weekly timetable
  bool _timetableSkipped = false;

  Future<void> _loadCommute() async {
    try {
      final data = await ApiService.commute();
      if (mounted)
        setState(() {
          _commute = data;
          _commuteError = null;
        });
    } catch (e) {
      if (e is ApiException && e.statusCode == 401) {
        await _logout();
        return;
      }
      if (mounted)
        setState(() => _commuteError = 'Could not load your timetable.');
    }
  }

  List<Trip> _trips = [];
  VerificationSummary? _verification;
  bool _loading = false;
  String? _error;

  bool get _isDriver => widget.role == 'DRIVER';

  @override
  void initState() {
    super.initState();
    _loadCommute();
    if (_isDriver) {
      _loadTrips();
      _loadVerification();
    }
  }

  Future<void> _logout() async {
    await PushService.unregister();
    await SessionService.clear();
    if (!mounted) return;
    Navigator.pushAndRemoveUntil(
      context,
      MaterialPageRoute(builder: (_) => const LoginScreen()),
      (route) => false,
    );
  }

  Future<void> _roleChanged(String newRole) async {
    if (!mounted) return;
    Navigator.pushAndRemoveUntil(
      context,
      MaterialPageRoute(
        builder: (_) => HomeScreen(
          fullName: SessionService.current?.fullName ?? widget.fullName,
          role: newRole,
        ),
      ),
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

  Future<void> _loadVerification() async {
    try {
      final v = await ApiService.verification();
      if (mounted) setState(() => _verification = v);
    } catch (_) {}
  }

  Future<void> _openVerification() async {
    await Navigator.push(
      context,
      MaterialPageRoute(builder: (_) => const VerificationScreen()),
    );
    if (mounted) _loadVerification();
  }

  Future<void> _openCreateTrip({String? rideType}) async {
    final v = _verification;
    if (v != null && !v.canDrive) {
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text(v.message ?? 'Complete your driver verification first'),
        ),
      );
      await _openVerification();
      return;
    }
    // added: choose Instant (leave now) or Scheduled (pre-booking) first
    final type = rideType ?? await chooseTripType(context);
    if (type == null || !mounted) return;
    final created = await Navigator.push<bool>(
      context,
      MaterialPageRoute(builder: (_) => CreateTripScreen(initialRideType: type)),
    );
    if (created == true && mounted) {
      ScaffoldMessenger.of(
        context,
      ).showSnackBar(const SnackBar(content: Text('Trip published')));
    }
    if (mounted) _loadTrips();
  }

  // ---------------- booking mode at start (added) ----------------

  Future<void> _openTimetableSetup() async {
    final data = _commute;
    if (data == null) return;
    // the existing weekly timetable editor; it closes itself after saving and _loadCommute
    // then brings the normal home screen
    await Navigator.push(
      context,
      MaterialPageRoute(
        builder: (_) => CommuteEditor(data: data, driver: _isDriver, onSave: _loadCommute),
      ),
    );
  }

  Future<void> _startInstant() async {
    setState(() => _timetableSkipped = true);
    if (_isDriver) {
      await _loadVerification();
      if (mounted) await _openCreateTrip(rideType: 'INSTANT');
      return;
    }
    final requested = await Navigator.push<bool>(
      context,
      MaterialPageRoute(builder: (_) => const InstantRideScreen()),
    );
    if (requested == true && mounted) _select(2);
  }

  Future<void> _openTrip(Trip t) async {
    await Navigator.push(
      context,
      MaterialPageRoute(builder: (_) => TripRequestsScreen(trip: t)),
    );
    if (mounted) _loadTrips();
  }

  void _select(int i) {
    setState(() {
      _index = i;
      _epoch++;
    });
    if (_isDriver && i <= 1) {
      _loadTrips();
      _loadVerification();
    }
  }

  Widget _body() {
    if (_commute?['eligible'] == true && _index == (_isDriver ? 3 : 4)) {
      return CommuteScreen(
        data: _commute!,
        driver: _isDriver,
        onSave: _loadCommute,
      );
    }
    if (_isDriver) {
      return switch (_index) {
        0 => DriverHomeTab(
          fullName: widget.fullName,
          trips: _trips,
          loading: _loading,
          error: _error,
          onRefresh: _loadTrips,
          onCreateTrip: _openCreateTrip,
          onOpenTrip: _openTrip,
          onSeeAll: () => _select(1),
          verification: _verification,
          onOpenVerification: _openVerification,
        ),
        1 => DriverTripsTab(
          trips: _trips,
          loading: _loading,
          error: _error,
          onRefresh: _loadTrips,
          onCreateTrip: _openCreateTrip,
          onOpenTrip: _openTrip,
        ),
        _ => ProfileScreen(
          fullName: widget.fullName,
          role: widget.role,
          onLogout: _logout,
          onRoleChanged: _roleChanged,
        ),
      };
    }

    final tab = switch (_index) {
      0 => PassengerHomeTab(fullName: widget.fullName, onGoTo: _select),
      1 => BookingModeScreen(onRequested: () => _select(2)), // Instant or Pre-booking
      2 => const MyBookingsScreen(),
      _ => ProfileScreen(
        fullName: widget.fullName,
        role: widget.role,
        onLogout: _logout,
        onRoleChanged: _roleChanged,
      ),
    };
    return KeyedSubtree(key: ValueKey('p$_index-$_epoch'), child: tab);
  }

  List<NavigationDestination> get _destinations {
    if (_isDriver) {
      return [
        NavigationDestination(
          icon: Icon(Icons.home_outlined),
          selectedIcon: Icon(Icons.home_rounded),
          label: 'Home',
        ),
        NavigationDestination(
          icon: Icon(Icons.route_outlined),
          selectedIcon: Icon(Icons.route_rounded),
          label: 'Trips',
        ),
        NavigationDestination(
          icon: Icon(Icons.person_outline_rounded),
          selectedIcon: Icon(Icons.person_rounded),
          label: 'Profile',
        ),
        if (_commute?['eligible'] == true)
          const NavigationDestination(
            icon: Icon(Icons.calendar_month),
            label: 'Weekly',
          ),
      ];
    }
    return [
      NavigationDestination(
        icon: Icon(Icons.home_outlined),
        selectedIcon: Icon(Icons.home_rounded),
        label: 'Home',
      ),
      NavigationDestination(
        icon: Icon(Icons.search_rounded),
        selectedIcon: Icon(Icons.search_rounded),
        label: 'Search',
      ),
      NavigationDestination(
        icon: Icon(Icons.commute_outlined),
        selectedIcon: Icon(Icons.commute_rounded),
        label: 'My rides',
      ),
      NavigationDestination(
        icon: Icon(Icons.person_outline_rounded),
        selectedIcon: Icon(Icons.person_rounded),
        label: 'Profile',
      ),
      if (_commute?['eligible'] == true)
        const NavigationDestination(
          icon: Icon(Icons.calendar_month),
          label: 'Weekly',
        ),
    ];
  }

  @override
  Widget build(BuildContext context) {
    if (_commute == null) {
      return Scaffold(body: Center(child: _commuteError == null
          ? const CircularProgressIndicator()
          : TextButton(onPressed: _loadCommute, child: Text('$_commuteError Retry'))));
    }
    if (_commute!['eligible'] == true && _commute!['schedule'] == null && !_timetableSkipped) {
      return RideModeStartScreen(
        driver: _isDriver,
        onInstant: _startInstant,
        onScheduled: _openTimetableSetup,
        onSkip: () => setState(() => _timetableSkipped = true),
        onLogout: _logout,
      );
    }
    return PopScope(
      canPop: _index == 0,
      onPopInvokedWithResult: (didPop, _) {
        if (!didPop) _select(0);
      },
      child: Scaffold(
        body: _body(),
        bottomNavigationBar: NavigationBar(
          selectedIndex: _index,
          onDestinationSelected: _select,
          destinations: _destinations,
        ),
      ),
    );
  }
}

