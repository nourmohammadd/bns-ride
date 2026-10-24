import 'package:flutter/material.dart';
import '../../core/theme/app_colors.dart';
import '../../core/theme/app_text.dart';
import '../../core/utils/format.dart';
import '../../core/widgets/message_banner.dart';
import '../../core/widgets/trip_card.dart';
import '../../models/trip.dart';
import '../../models/university.dart';
import '../../services/api_service.dart';
import '../../services/session_service.dart';
import '../auth/login_screen.dart';

class SearchTripsScreen extends StatefulWidget {
  const SearchTripsScreen({super.key});

  @override
  State<SearchTripsScreen> createState() => _SearchTripsScreenState();
}

class _SearchTripsScreenState extends State<SearchTripsScreen> {
  List<University> _universities = [];
  List<Trip> _trips = [];
  int? _universityId;
  String _direction = 'ALL';
  DateTime? _date;
  bool _loading = true;
  int? _bookingId;
  String? _error;

  @override
  void initState() {
    super.initState();
    _init();
  }

  Future<void> _init() async {
    try {
      final unis = await ApiService.universities();
      if (!mounted) return;
      setState(() => _universities = unis);
    } catch (_) {}
    await _search();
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

  Future<void> _search() async {
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      final trips = await ApiService.searchTrips(
        universityId: _universityId,
        direction: _direction == 'ALL' ? null : _direction,
        date: _date,
      );
      if (!mounted) return;
      setState(() => _trips = trips);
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

  void _snack(String text) {
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(text)));
  }

  Future<void> _book(Trip t) async {
    setState(() => _bookingId = t.id);
    try {
      await ApiService.bookTrip(t.id);
      if (!mounted) return;
      _snack('Request sent to the driver');
      await _search();
    } on ApiException catch (e) {
      if (e.statusCode == 401) {
        await _goToLogin();
        return;
      }
      if (mounted) _snack(e.message);
    } catch (_) {
      if (mounted) _snack('Cannot reach the server. Is it running?');
    } finally {
      if (mounted) setState(() => _bookingId = null);
    }
  }

  Future<void> _pickDate() async {
    final now = DateTime.now();
    final picked = await showDatePicker(
      context: context,
      initialDate: _date ?? now,
      firstDate: DateTime(now.year, now.month, now.day),
      lastDate: now.add(const Duration(days: 90)),
    );
    if (picked != null) {
      setState(() => _date = picked);
      _search();
    }
  }

  Widget _filters() {
    return Container(
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: Colors.white,
        borderRadius: BorderRadius.circular(16),
        border: Border.all(color: AppColors.border),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const Text('UNIVERSITY', style: AppText.fieldLabel),
          const SizedBox(height: 8),
          Container(
            height: 52,
            padding: const EdgeInsets.symmetric(horizontal: 14),
            decoration: BoxDecoration(
              color: AppColors.field,
              borderRadius: BorderRadius.circular(12),
            ),
            child: DropdownButtonHideUnderline(
              child: DropdownButton<int?>(
                isExpanded: true,
                value: _universityId,
                items: [
                  const DropdownMenuItem<int?>(
                    value: null,
                    child: Text('All universities'),
                  ),
                  ..._universities.map(
                    (u) => DropdownMenuItem<int?>(
                      value: u.id,
                      child: Text(u.name, overflow: TextOverflow.ellipsis),
                    ),
                  ),
                ],
                onChanged: (v) {
                  setState(() => _universityId = v);
                  _search();
                },
              ),
            ),
          ),
          const SizedBox(height: 16),
          const Text('DIRECTION', style: AppText.fieldLabel),
          const SizedBox(height: 8),
          SizedBox(
            width: double.infinity,
            child: SegmentedButton<String>(
              segments: const [
                ButtonSegment(value: 'ALL', label: Text('All')),
                ButtonSegment(value: 'TO_UNIVERSITY', label: Text('To uni')),
                ButtonSegment(
                  value: 'FROM_UNIVERSITY',
                  label: Text('From uni'),
                ),
              ],
              selected: {_direction},
              onSelectionChanged: (s) {
                setState(() => _direction = s.first);
                _search();
              },
            ),
          ),
          const SizedBox(height: 16),
          Row(
            children: [
              Expanded(
                child: OutlinedButton.icon(
                  onPressed: _pickDate,
                  icon: const Icon(Icons.calendar_today_outlined, size: 18),
                  label: Text(_date == null ? 'Any date' : formatDate(_date!)),
                ),
              ),
              if (_date != null)
                IconButton(
                  tooltip: 'Clear date',
                  icon: const Icon(Icons.close_rounded),
                  onPressed: () {
                    setState(() => _date = null);
                    _search();
                  },
                ),
            ],
          ),
        ],
      ),
    );
  }

  Widget _tripItem(Trip t) {
    final busy = _bookingId == t.id;
    return Padding(
      padding: const EdgeInsets.only(bottom: 14),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          TripCard(trip: t, showDriver: true),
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
                  t.driverName,
                  overflow: TextOverflow.ellipsis,
                  style: const TextStyle(
                    color: AppColors.textMuted,
                    fontWeight: FontWeight.w600,
                  ),
                ),
              ),
              FilledButton(
                onPressed: _bookingId != null ? null : () => _book(t),
                child: busy
                    ? const SizedBox(
                        width: 18,
                        height: 18,
                        child: CircularProgressIndicator(
                          strokeWidth: 2,
                          color: Colors.white,
                        ),
                      )
                    : const Text('Request seat'),
              ),
            ],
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
          'Find a trip',
          style: TextStyle(fontWeight: FontWeight.w700),
        ),
      ),
      body: RefreshIndicator(
        onRefresh: _search,
        child: ListView(
          physics: const AlwaysScrollableScrollPhysics(),
          padding: const EdgeInsets.all(20),
          children: [
            _filters(),
            const SizedBox(height: 16),
            if (_error != null) MessageBanner(message: _error!),
            if (_loading && _trips.isEmpty)
              const Padding(
                padding: EdgeInsets.symmetric(vertical: 32),
                child: Center(child: CircularProgressIndicator()),
              )
            else if (_trips.isEmpty && _error == null)
              const Padding(
                padding: EdgeInsets.symmetric(vertical: 32),
                child: Center(
                  child: Text(
                    'No trips match your search',
                    style: TextStyle(
                      color: AppColors.textMuted,
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                ),
              )
            else
              ..._trips.map(_tripItem),
          ],
        ),
      ),
    );
  }
}
