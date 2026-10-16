import 'package:flutter/material.dart';
import '../../core/theme/app_colors.dart';
import '../../core/theme/app_text.dart';
import '../../core/utils/format.dart';
import '../../core/widgets/bns_text_field.dart';
import '../../core/widgets/message_banner.dart';
import '../../core/widgets/primary_button.dart';
import '../../models/university.dart';
import '../../services/api_service.dart';
import '../../services/session_service.dart';
import '../auth/login_screen.dart';

class CreateTripScreen extends StatefulWidget {
  const CreateTripScreen({super.key});

  @override
  State<CreateTripScreen> createState() => _CreateTripScreenState();
}

class _CreateTripScreenState extends State<CreateTripScreen> {
  final _placeController = TextEditingController();

  List<University> _universities = [];
  int? _universityId;
  bool _loadingUnis = true;

  String _direction = 'TO_UNIVERSITY';
  DateTime _date = DateTime.now().add(const Duration(days: 1));
  TimeOfDay _time = const TimeOfDay(hour: 8, minute: 0);
  int _seats = 3;
  bool _femaleOnly = false;
  bool _loading = false;
  String? _error;

  bool get _toUni => _direction == 'TO_UNIVERSITY';

  @override
  void initState() {
    super.initState();
    _loadUniversities();
  }

  @override
  void dispose() {
    _placeController.dispose();
    super.dispose();
  }

  Future<void> _loadUniversities() async {
    try {
      final list = await ApiService.universities();
      if (!mounted) return;
      setState(() => _universities = list);
    } catch (_) {
      if (mounted) {
        setState(
          () => _error = 'Could not load universities. Is the server running?',
        );
      }
    } finally {
      if (mounted) setState(() => _loadingUnis = false);
    }
  }

  DateTime get _departure =>
      DateTime(_date.year, _date.month, _date.day, _time.hour, _time.minute);

  Future<void> _pickDate() async {
    final now = DateTime.now();
    final picked = await showDatePicker(
      context: context,
      initialDate: _date,
      firstDate: DateTime(now.year, now.month, now.day),
      lastDate: now.add(const Duration(days: 90)),
    );
    if (picked != null) setState(() => _date = picked);
  }

  Future<void> _pickTime() async {
    final picked = await showTimePicker(context: context, initialTime: _time);
    if (picked != null) setState(() => _time = picked);
  }

  Future<void> _publish() async {
    final place = _placeController.text.trim();

    if (_universityId == null) {
      setState(() => _error = 'Please choose a university');
      return;
    }
    if (place.isEmpty) {
      setState(() => _error = 'Please enter the location');
      return;
    }
    if (!_departure.isAfter(DateTime.now())) {
      setState(() => _error = 'Departure time must be in the future');
      return;
    }

    setState(() {
      _loading = true;
      _error = null;
    });

    try {
      await ApiService.createTrip(
        universityId: _universityId!,
        direction: _direction,
        otherLocation: place,
        departureTime: toServerFormat(_departure),
        seats: _seats,
        femaleOnly: _femaleOnly,
      );
      if (!mounted) return;
      Navigator.pop(context, true);
    } on ApiException catch (e) {
      if (!mounted) return;
      if (e.statusCode == 401) {
        await SessionService.clear();
        if (!mounted) return;
        Navigator.pushAndRemoveUntil(
          context,
          MaterialPageRoute(builder: (_) => const LoginScreen()),
          (route) => false,
        );
        return;
      }
      setState(() => _error = e.message);
    } catch (_) {
      if (mounted) {
        setState(() => _error = 'Cannot reach the server. Is it running?');
      }
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  Widget _directionSelector() {
    return SizedBox(
      width: double.infinity,
      child: SegmentedButton<String>(
        segments: const [
          ButtonSegment(value: 'TO_UNIVERSITY', label: Text('To university')),
          ButtonSegment(
            value: 'FROM_UNIVERSITY',
            label: Text('From university'),
          ),
        ],
        selected: {_direction},
        onSelectionChanged: (s) => setState(() => _direction = s.first),
      ),
    );
  }

  Widget _universityDropdown() {
    return Container(
      height: 52,
      padding: const EdgeInsets.symmetric(horizontal: 14),
      decoration: BoxDecoration(
        color: AppColors.field,
        borderRadius: BorderRadius.circular(12),
      ),
      child: DropdownButtonHideUnderline(
        child: DropdownButton<int>(
          isExpanded: true,
          value: _universityId,
          hint: Text(_loadingUnis ? 'Loading...' : 'Select university'),
          items: _universities
              .map(
                (u) => DropdownMenuItem<int>(
                  value: u.id,
                  child: Text(
                    '${u.name} · ${u.city}',
                    overflow: TextOverflow.ellipsis,
                  ),
                ),
              )
              .toList(),
          onChanged: (v) => setState(() => _universityId = v),
        ),
      ),
    );
  }

  Widget _seatsStepper() {
    return Container(
      height: 52,
      decoration: BoxDecoration(
        color: AppColors.field,
        borderRadius: BorderRadius.circular(12),
      ),
      child: Row(
        children: [
          IconButton(
            icon: const Icon(Icons.remove_rounded),
            onPressed: _seats > 1 ? () => setState(() => _seats--) : null,
          ),
          Expanded(
            child: Center(
              child: Text(
                '$_seats',
                style: const TextStyle(
                  fontSize: 18,
                  fontWeight: FontWeight.w800,
                  color: AppColors.textDark,
                ),
              ),
            ),
          ),
          IconButton(
            icon: const Icon(Icons.add_rounded),
            onPressed: _seats < 8 ? () => setState(() => _seats++) : null,
          ),
        ],
      ),
    );
  }

  Widget _femaleOnlyRow() {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 8),
      decoration: BoxDecoration(
        color: AppColors.field,
        borderRadius: BorderRadius.circular(12),
      ),
      child: Row(
        children: [
          const Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  'Female only',
                  style: TextStyle(
                    fontWeight: FontWeight.w700,
                    color: AppColors.textDark,
                  ),
                ),
                SizedBox(height: 2),
                Text(
                  'Restrict passengers to women',
                  style: TextStyle(color: AppColors.textMuted, fontSize: 12),
                ),
              ],
            ),
          ),
          Switch(
            value: _femaleOnly,
            onChanged: (v) => setState(() => _femaleOnly = v),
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
          'Create a trip',
          style: TextStyle(fontWeight: FontWeight.w700),
        ),
      ),
      body: SingleChildScrollView(
        padding: const EdgeInsets.all(20),
        child: Container(
          padding: const EdgeInsets.all(20),
          decoration: BoxDecoration(
            color: Colors.white,
            borderRadius: BorderRadius.circular(16),
            border: Border.all(color: AppColors.border),
          ),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              const Text('DIRECTION', style: AppText.fieldLabel),
              const SizedBox(height: 8),
              _directionSelector(),
              const SizedBox(height: 18),
              const Text('UNIVERSITY', style: AppText.fieldLabel),
              const SizedBox(height: 8),
              _universityDropdown(),
              const SizedBox(height: 18),
              BnsTextField(
                label: _toUni ? 'From (pickup area)' : 'To (drop-off area)',
                hint: _toUni
                    ? 'e.g. Ramallah City Center'
                    : 'e.g. Nablus, Rafidia',
                controller: _placeController,
                textInputAction: TextInputAction.done,
              ),
              const SizedBox(height: 18),
              Row(
                children: [
                  Expanded(
                    child: _PickerField(
                      label: 'Date',
                      value: formatDate(_date),
                      icon: Icons.calendar_today_outlined,
                      onTap: _pickDate,
                    ),
                  ),
                  const SizedBox(width: 12),
                  Expanded(
                    child: _PickerField(
                      label: 'Time',
                      value: _time.format(context),
                      icon: Icons.access_time_rounded,
                      onTap: _pickTime,
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 18),
              const Text('AVAILABLE SEATS', style: AppText.fieldLabel),
              const SizedBox(height: 8),
              _seatsStepper(),
              const SizedBox(height: 14),
              _femaleOnlyRow(),
              const SizedBox(height: 24),
              if (_error != null) MessageBanner(message: _error!),
              PrimaryButton(
                label: 'Publish trip',
                onPressed: _publish,
                loading: _loading,
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _PickerField extends StatelessWidget {
  final String label;
  final String value;
  final IconData icon;
  final VoidCallback onTap;

  const _PickerField({
    required this.label,
    required this.value,
    required this.icon,
    required this.onTap,
  });

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(label.toUpperCase(), style: AppText.fieldLabel),
        const SizedBox(height: 8),
        Material(
          color: AppColors.field,
          borderRadius: BorderRadius.circular(12),
          child: InkWell(
            onTap: onTap,
            borderRadius: BorderRadius.circular(12),
            child: SizedBox(
              height: 52,
              child: Padding(
                padding: const EdgeInsets.symmetric(horizontal: 14),
                child: Row(
                  children: [
                    Icon(icon, size: 18, color: AppColors.primary),
                    const SizedBox(width: 8),
                    Expanded(
                      child: Text(
                        value,
                        overflow: TextOverflow.ellipsis,
                        style: const TextStyle(
                          fontSize: 14.5,
                          color: AppColors.textDark,
                        ),
                      ),
                    ),
                  ],
                ),
              ),
            ),
          ),
        ),
      ],
    );
  }
}
