import 'package:flutter/material.dart';
import '../../services/api_service.dart';
import 'message_banner.dart';
import 'primary_button.dart';

const _driverCategories = <(String, String)>[
  ('UNSAFE_DRIVING', 'Unsafe driving'),
  ('HARASSMENT', 'Harassment or rude behaviour'),
  ('NO_SHOW', 'Did not show up'),
  ('WRONG_VEHICLE', 'Wrong vehicle or plate'),
  ('FAKE_INFO', 'Fake or wrong information'),
  ('OTHER', 'Something else'),
];

const _passengerCategories = <(String, String)>[
  ('NO_SHOW', 'Did not show up'),
  ('LATE', 'Was late to the pickup point'),
  ('HARASSMENT', 'Harassment or rude behaviour'),
  ('CAR_DAMAGE', 'Damaged or dirtied the car'),
  ('DISRUPTIVE', 'Disruptive or unsafe in the car'),
  ('EXTRA_PASSENGER', 'Brought an extra person'),
  ('FAKE_INFO', 'Fake or wrong information'),
  ('OTHER', 'Something else'),
];

/// Asks what went wrong with the other person of a trip and sends it to the BNS Ride team.
/// Returns true when the report was sent.
Future<bool> showReportSheet(
  BuildContext context, {
  required int bookingId,
  required String partnerName,
  required bool reportingPassenger,
}) async {
  final sent = await showModalBottomSheet<bool>(
    context: context,
    isScrollControlled: true,
    showDragHandle: true,
    builder: (_) => _ReportSheet(
      bookingId: bookingId,
      partnerName: partnerName,
      reportingPassenger: reportingPassenger,
    ),
  );
  return sent ?? false;
}

class _ReportSheet extends StatefulWidget {
  final int bookingId;
  final String partnerName;
  final bool reportingPassenger;

  const _ReportSheet({
    required this.bookingId,
    required this.partnerName,
    required this.reportingPassenger,
  });

  @override
  State<_ReportSheet> createState() => _ReportSheetState();
}

class _ReportSheetState extends State<_ReportSheet> {
  final _details = TextEditingController();
  String? _category;
  bool _sending = false;
  String? _error;

  @override
  void dispose() {
    _details.dispose();
    super.dispose();
  }

  Future<void> _send() async {
    final category = _category;
    if (category == null) {
      setState(() => _error = 'Choose what happened');
      return;
    }
    final text = _details.text.trim();
    if (category == 'OTHER' && text.length < 10) {
      setState(
        () => _error = 'Please describe what happened (at least 10 characters)',
      );
      return;
    }

    setState(() {
      _sending = true;
      _error = null;
    });
    try {
      await ApiService.submitReport(
        bookingId: widget.bookingId,
        category: category,
        details: text,
      );
      if (!mounted) return;
      Navigator.pop(context, true);
    } on ApiException catch (e) {
      if (!mounted) return;
      setState(() {
        _error = e.message;
        _sending = false;
      });
    } catch (_) {
      if (!mounted) return;
      setState(() {
        _error = 'Could not send the report. Check your connection';
        _sending = false;
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    final bottom = MediaQuery.of(context).viewInsets.bottom;
    final theme = Theme.of(context);
    return Padding(
      padding: EdgeInsets.fromLTRB(20, 0, 20, 20 + bottom),
      child: SingleChildScrollView(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              'Report ${widget.partnerName}',
              style: theme.textTheme.titleLarge?.copyWith(
                fontWeight: FontWeight.w800,
              ),
            ),
            const SizedBox(height: 6),
            Text(
              'Tell us what happened. Our team reads every report, and the other person is not told who sent it.',
              style: theme.textTheme.bodyMedium,
            ),
            const SizedBox(height: 16),
            Wrap(
              spacing: 8,
              runSpacing: 8,
              children: [
                for (final c
                    in widget.reportingPassenger
                        ? _passengerCategories
                        : _driverCategories)
                  ChoiceChip(
                    label: Text(c.$2),
                    selected: _category == c.$1,
                    onSelected: _sending
                        ? null
                        : (_) => setState(() => _category = c.$1),
                  ),
              ],
            ),
            const SizedBox(height: 16),
            TextField(
              controller: _details,
              enabled: !_sending,
              maxLines: 4,
              maxLength: 500,
              textCapitalization: TextCapitalization.sentences,
              decoration: const InputDecoration(
                hintText: 'What happened? (optional, but it helps)',
              ),
            ),
            if (_error != null) ...[
              const SizedBox(height: 8),
              MessageBanner(message: _error!),
            ],
            const SizedBox(height: 8),
            PrimaryButton(
              label: 'Send report',
              loading: _sending,
              onPressed: _send,
            ),
          ],
        ),
      ),
    );
  }
}
