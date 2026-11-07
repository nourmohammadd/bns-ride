import 'package:flutter/material.dart';
import '../../core/theme/app_colors.dart';
import '../../core/theme/app_text.dart';
import '../../core/utils/format.dart';
import '../../core/utils/geo.dart';
import '../../core/widgets/message_banner.dart';
import '../../core/widgets/status_chip.dart';
import '../../models/maps_models.dart';
import '../../models/trip.dart';
import '../../services/api_service.dart';

/// Shows the Greedy Ride Matching result for a driver's trip (added for Google Maps).
/// Returns true when the driver accepted requests from it.
Future<bool?> showMatchingSheet(BuildContext context, Trip trip) {
  return showModalBottomSheet<bool>(
    context: context,
    isScrollControlled: true,
    useSafeArea: true,
    builder: (_) => DraggableScrollableSheet(
      expand: false,
      initialChildSize: 0.85,
      minChildSize: 0.5,
      maxChildSize: 0.95,
      builder: (context, controller) => _MatchingSheet(trip: trip, controller: controller),
    ),
  );
}

class _MatchingSheet extends StatefulWidget {
  final Trip trip;
  final ScrollController controller;

  const _MatchingSheet({required this.trip, required this.controller});

  @override
  State<_MatchingSheet> createState() => _MatchingSheetState();
}

class _MatchingSheetState extends State<_MatchingSheet> {
  MatchingInfo? _info;
  String? _error;
  bool _loading = true;
  bool _accepting = false;
  bool _acceptedAny = false;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      final info = await ApiService.tripMatching(widget.trip.id);
      if (mounted) setState(() => _info = info);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } catch (_) {
      if (mounted) setState(() => _error = 'Cannot reach the server. Is it running?');
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  /// Accepts the suggested requests one by one through the existing accept endpoint.
  Future<void> _acceptSuggested() async {
    final info = _info;
    if (info == null) return;
    setState(() => _accepting = true);
    int done = 0;
    String? failure;
    for (final s in info.suggested) {
      try {
        await ApiService.acceptBooking(s.bookingId);
        done++;
      } on ApiException catch (e) {
        failure = '${s.passengerName}: ${e.message}';
        break;
      } catch (_) {
        failure = 'Cannot reach the server. Is it running?';
        break;
      }
    }
    if (!mounted) return;
    _acceptedAny = _acceptedAny || done > 0;
    setState(() => _accepting = false);
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(content: Text(failure == null ? 'Accepted $done request${done == 1 ? '' : 's'}' : 'Accepted $done. $failure')),
    );
    Navigator.pop(context, _acceptedAny);
  }

  String _time(DateTime? t) => t == null ? '' : '${two(t.hour)}:${two(t.minute)}';

  Widget _suggested(SuggestedRequest s) {
    return Container(
      margin: const EdgeInsets.only(bottom: 10),
      padding: const EdgeInsets.all(12),
      decoration: BoxDecoration(
        color: AppColors.successBg,
        borderRadius: BorderRadius.circular(14),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              CircleAvatar(
                radius: 12,
                backgroundColor: Colors.white,
                child: Text('${s.round}', style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w800)),
              ),
              const SizedBox(width: 8),
              Expanded(child: Text(s.passengerName, style: AppText.cardTitle)),
              StatusChip(label: '${(s.score * 100).round()}% match', kind: ChipKind.success),
            ],
          ),
          const SizedBox(height: 8),
          Wrap(
            spacing: 6,
            runSpacing: 6,
            children: [
              StatusChip(
                label: s.addedSeconds < 60 ? 'No detour' : '+${formatDuration(s.addedSeconds)}',
                icon: Icons.timer_outlined,
              ),
              StatusChip(label: '+${formatDistance(s.addedMeters)}', icon: Icons.route_outlined),
              if (s.estimatedPickupTime != null)
                StatusChip(label: 'Pickup ${_time(s.estimatedPickupTime)}', icon: Icons.schedule_rounded),
              if (s.pickup?.label != null) StatusChip(label: s.pickup!.label!, icon: Icons.place_outlined),
            ],
          ),
          const SizedBox(height: 6),
          Text(s.explanation, style: AppText.caption),
        ],
      ),
    );
  }

  Widget _notSuggested(NotSuggestedRequest r) {
    return Padding(
      padding: const EdgeInsets.only(bottom: 10),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const Icon(Icons.remove_circle_outline, size: 18, color: AppColors.textMuted),
          const SizedBox(width: 8),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(r.passengerName, style: const TextStyle(fontWeight: FontWeight.w700)),
                for (final reason in r.reasons) Text('• $reason', style: AppText.caption),
              ],
            ),
          ),
        ],
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final info = _info;
    final proposed = info?.proposedRoute;
    return ListView(
      controller: widget.controller,
      padding: const EdgeInsets.fromLTRB(20, 12, 20, 24),
      children: [
        Center(
          child: Container(
            width: 40,
            height: 4,
            decoration: BoxDecoration(color: AppColors.border, borderRadius: BorderRadius.circular(2)),
          ),
        ),
        const SizedBox(height: 14),
        const Text('Smart matching', style: AppText.heading),
        const SizedBox(height: 4),
        const Text(
          'Greedy matching ranks pending requests by detour, distance from your route, pickup time '
          'and destination. It is a suggestion: you still decide who to accept.',
          style: AppText.caption,
        ),
        const SizedBox(height: 14),
        if (_loading)
          const Padding(
            padding: EdgeInsets.symmetric(vertical: 40),
            child: Center(child: CircularProgressIndicator()),
          )
        else if (_error != null)
          MessageBanner(message: _error!)
        else if (info != null) ...[
          if (info.message != null) MessageBanner(message: info.message!, isError: !info.available),
          if (info.estimated)
            const MessageBanner(message: 'Google Maps is not available right now: road values are approximate.'),
          if (info.suggested.isNotEmpty) ...[
            Text('SUGGESTED (${info.suggested.length})', style: AppText.fieldLabel),
            const SizedBox(height: 8),
            ...info.suggested.map(_suggested),
          ],
          if (proposed != null && proposed.stops.isNotEmpty) ...[
            const SizedBox(height: 6),
            const Text('PROPOSED PICKUP ORDER', style: AppText.fieldLabel),
            const SizedBox(height: 6),
            for (final s in proposed.stops)
              Padding(
                padding: const EdgeInsets.symmetric(vertical: 2),
                child: Text('${s.order}. ${s.label}${s.eta == null ? '' : ' · ${_time(s.eta)}'}', style: AppText.body),
              ),
            const SizedBox(height: 6),
            Text(
              'Trip ${formatDuration(proposed.finalDurationSeconds)} with these passengers '
              '(direct ${formatDuration(info.directDurationSeconds)}). '
              'Greedy order ${formatDuration(proposed.greedyDurationSeconds)}'
              '${proposed.twoOptImprovementSeconds > 0 ? ', 2-opt improved it by ${formatDuration(proposed.twoOptImprovementSeconds)}' : ', 2-opt found no shorter order'}.',
              style: AppText.caption,
            ),
          ],
          if (info.notSuggested.isNotEmpty) ...[
            const SizedBox(height: 16),
            Text('NOT SUGGESTED (${info.notSuggested.length})', style: AppText.fieldLabel),
            const SizedBox(height: 8),
            ...info.notSuggested.map(_notSuggested),
          ],
          const SizedBox(height: 16),
          if (info.suggested.isNotEmpty)
            SizedBox(
              width: double.infinity,
              height: 50,
              child: FilledButton.icon(
                onPressed: _accepting ? null : _acceptSuggested,
                icon: const Icon(Icons.check_rounded),
                label: Text(_accepting ? 'Accepting…' : 'Accept suggested (${info.suggested.length})'),
              ),
            ),
          TextButton(
            onPressed: _accepting ? null : _load,
            child: const Text('Recalculate'),
          ),
        ],
      ],
    );
  }
}
