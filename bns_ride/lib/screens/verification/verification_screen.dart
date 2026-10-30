import 'package:flutter/material.dart';
import '../../core/theme/app_colors.dart';
import '../../core/theme/app_spacing.dart';
import '../../core/theme/app_text.dart';
import '../../core/widgets/app_card.dart';
import '../../core/widgets/message_banner.dart';
import '../../core/widgets/status_chip.dart';
import '../../models/driver_verification.dart';
import '../../services/api_service.dart';
import '../../services/session_service.dart';
import '../auth/login_screen.dart';
import 'document_screen.dart';

class VerificationScreen extends StatefulWidget {
  const VerificationScreen({super.key});

  @override
  State<VerificationScreen> createState() => _VerificationScreenState();
}

class _VerificationScreenState extends State<VerificationScreen> {
  VerificationSummary? _summary;
  bool _loading = true;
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
      final s = await ApiService.verification();
      if (!mounted) return;
      setState(() => _summary = s);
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

  Future<void> _open(String type, DocState state) async {
    final done = await Navigator.push<bool>(
      context,
      MaterialPageRoute(
        builder: (_) => DocumentScreen(type: type, current: state),
      ),
    );
    if (done == true) _load();
  }

  (String, ChipKind) _chip(DocState d) {
    switch (d.status) {
      case 'APPROVED':
        final left = d.daysLeft ?? 999;
        return left <= 30
            ? ('Expires in $left d', ChipKind.warning)
            : (
                d.level == 'VERIFIED' ? 'Verified' : 'Accepted',
                ChipKind.success,
              );
      case 'NEEDS_REVIEW':
        return ('Under review', ChipKind.warning);
      case 'REJECTED':
        return ('Rejected', ChipKind.danger);
      case 'EXPIRED':
        return ('Expired', ChipKind.danger);
      default:
        return ('Not added', ChipKind.neutral);
    }
  }

  Widget _line(String text) => Padding(
    padding: const EdgeInsets.only(top: 4),
    child: Text(text, style: AppText.caption),
  );

  Widget _docCard({
    required String type,
    required String title,
    required IconData icon,
    required DocState d,
  }) {
    final (chipText, chipKind) = _chip(d);
    final isVehicle = type == 'VEHICLE_LICENSE';

    final details = <String>[];
    if (d.submitted && d.expiryDate != null) {
      details.add('Expires ${d.expiryDate}');
    }
    if (isVehicle && d.vehicleMake != null) {
      details.add(
        '${d.vehicleMake} ${d.vehicleModel ?? ''}'
        '${d.vehicleYear == null ? '' : ' (${d.vehicleYear})'}',
      );
      if (d.plateNumber != null) details.add('Plate ${d.plateNumber}');
    }
    if (!isVehicle && d.documentNumberMasked != null) {
      details.add('Number ${d.documentNumberMasked}');
    }

    final canUpload = d.status != 'NEEDS_REVIEW';
    final buttonLabel = switch (d.status) {
      'NOT_SUBMITTED' => 'Add',
      'APPROVED' => 'Renew',
      _ => 'Upload again',
    };

    return Padding(
      padding: const EdgeInsets.only(bottom: AppSpacing.md),
      child: AppCard(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              children: [
                Container(
                  width: 44,
                  height: 44,
                  decoration: BoxDecoration(
                    color: AppColors.infoBg,
                    borderRadius: BorderRadius.circular(12),
                  ),
                  child: Icon(icon, color: AppColors.primary),
                ),
                const SizedBox(width: 12),
                Expanded(child: Text(title, style: AppText.cardTitle)),
                StatusChip(label: chipText, kind: chipKind),
              ],
            ),
            const SizedBox(height: 10),
            for (final line in details) _line(line),
            if (d.status == 'REJECTED' && (d.note ?? '').isNotEmpty)
              _line('Reason: ${d.note}'),
            if (d.status == 'NEEDS_REVIEW')
              _line(
                'We are checking it. You will be notified when it is done.',
              ),
            if (d.pendingStatus == 'NEEDS_REVIEW')
              _line('Your renewed document is under review.'),
            if (d.pendingStatus == 'REJECTED')
              _line(
                'Your renewed document was rejected: ${d.pendingNote ?? ''}',
              ),
            if (canUpload) ...[
              const SizedBox(height: 12),
              SizedBox(
                width: double.infinity,
                height: 46,
                child: d.status == 'APPROVED'
                    ? OutlinedButton(
                        onPressed: () => _open(type, d),
                        child: Text(buttonLabel),
                      )
                    : FilledButton(
                        onPressed: () => _open(type, d),
                        child: Text(buttonLabel),
                      ),
              ),
            ],
          ],
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final s = _summary;
    return Scaffold(
      appBar: AppBar(title: const Text('Driver verification')),
      body: RefreshIndicator(
        onRefresh: _load,
        child: ListView(
          physics: const AlwaysScrollableScrollPhysics(),
          padding: const EdgeInsets.all(AppSpacing.xl),
          children: [
            Text(
              'Riders trust drivers who are verified. Photograph each document with the camera, in good light, with all four corners visible.',
              style: AppText.subtitle,
            ),
            const SizedBox(height: AppSpacing.lg),
            if (_error != null) MessageBanner(message: _error!),
            if (_loading && s == null)
              const Padding(
                padding: EdgeInsets.symmetric(vertical: 32),
                child: Center(child: CircularProgressIndicator()),
              )
            else if (s != null) ...[
              if (!s.canDrive && s.message != null)
                MessageBanner(message: s.message!),
              _docCard(
                type: 'DRIVING_LICENSE',
                title: 'Driving license',
                icon: Icons.badge_outlined,
                d: s.license,
              ),
              _docCard(
                type: 'VEHICLE_LICENSE',
                title: 'Vehicle license',
                icon: Icons.directions_car_outlined,
                d: s.vehicle,
              ),
            ],
          ],
        ),
      ),
    );
  }
}
