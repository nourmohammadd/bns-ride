import 'package:flutter/material.dart';
import '../../core/theme/app_colors.dart';
import '../../core/theme/app_spacing.dart';
import '../../core/theme/app_text.dart';
import '../../core/widgets/app_card.dart';
import '../../core/widgets/message_banner.dart';
import '../../core/widgets/status_chip.dart';
import '../../core/widgets/user_avatar.dart';
import '../../models/rating_target.dart';
import '../../services/api_service.dart';
import '../../services/session_service.dart';
import '../auth/login_screen.dart';

class RateTripScreen extends StatefulWidget {
  final int tripId;
  final String routeLabel;

  const RateTripScreen({
    super.key,
    required this.tripId,
    required this.routeLabel,
  });

  @override
  State<RateTripScreen> createState() => _RateTripScreenState();
}

class _RateTripScreenState extends State<RateTripScreen> {
  static const _labels = ['Poor', 'Fair', 'Good', 'Very good', 'Excellent'];

  List<RatingTarget> _targets = [];
  final Map<int, int> _scores = {};
  final Map<int, TextEditingController> _comments = {};
  bool _loading = true;
  int? _sendingId;
  String? _error;

  @override
  void initState() {
    super.initState();
    _load();
  }

  @override
  void dispose() {
    for (final c in _comments.values) {
      c.dispose();
    }
    super.dispose();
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
      final list = await ApiService.ratingTargets(widget.tripId);
      if (!mounted) return;
      for (final t in list) {
        _comments.putIfAbsent(t.userId, () => TextEditingController());
      }
      setState(() => _targets = list);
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

  Future<void> _submit(RatingTarget t) async {
    final score = _scores[t.userId] ?? 0;
    if (score == 0) {
      _snack('Choose a star rating first');
      return;
    }
    setState(() => _sendingId = t.userId);
    try {
      await ApiService.submitRating(
        tripId: widget.tripId,
        rateeId: t.userId,
        score: score,
        comment: _comments[t.userId]?.text.trim(),
      );
      if (!mounted) return;
      _snack('Thanks for your feedback');
      await _load();
    } on ApiException catch (e) {
      if (e.statusCode == 401) {
        await _goToLogin();
        return;
      }
      if (mounted) _snack(e.message);
    } catch (_) {
      if (mounted) _snack('Cannot reach the server. Is it running?');
    } finally {
      if (mounted) setState(() => _sendingId = null);
    }
  }

  Widget _stars(RatingTarget t) {
    final current = t.rated ? (t.score ?? 0) : (_scores[t.userId] ?? 0);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Row(
          children: List.generate(5, (i) {
            final filled = i < current;
            return IconButton(
              visualDensity: VisualDensity.compact,
              onPressed: t.rated
                  ? null
                  : () => setState(() => _scores[t.userId] = i + 1),
              icon: Icon(
                filled ? Icons.star_rounded : Icons.star_outline_rounded,
                size: 36,
                color: filled ? AppColors.warning : AppColors.textMuted,
              ),
            );
          }),
        ),
        if (current > 0)
          Padding(
            padding: const EdgeInsets.only(left: 8),
            child: Text(_labels[current - 1], style: AppText.caption),
          ),
      ],
    );
  }

  Widget _card(RatingTarget t) {
    final busy = _sendingId == t.userId;
    final roleLabel = t.role == 'DRIVER' ? 'Driver' : 'Passenger';

    return Padding(
      padding: const EdgeInsets.only(bottom: AppSpacing.md),
      child: AppCard(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              children: [
                UserAvatar(
                  userId: t.userId,
                  hasPhoto: true,
                  version: 0,
                  name: t.name,
                  size: 46,
                ),
                const SizedBox(width: 12),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        t.name,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: AppText.cardTitle,
                      ),
                      const SizedBox(height: 2),
                      Text(roleLabel, style: AppText.caption),
                    ],
                  ),
                ),
                if (t.rated)
                  StatusChip(
                    label: 'Rated ${t.score}/5',
                    kind: ChipKind.success,
                    icon: Icons.check_rounded,
                  ),
              ],
            ),
            const SizedBox(height: AppSpacing.md),
            _stars(t),
            if (!t.rated) ...[
              const SizedBox(height: AppSpacing.sm),
              TextField(
                controller: _comments[t.userId],
                maxLines: 2,
                maxLength: 300,
                textInputAction: TextInputAction.done,
                decoration: const InputDecoration(
                  hintText: 'Add a comment (optional)',
                ),
              ),
              const SizedBox(height: AppSpacing.sm),
              SizedBox(
                width: double.infinity,
                height: 48,
                child: FilledButton(
                  onPressed: _sendingId != null ? null : () => _submit(t),
                  child: busy
                      ? const SizedBox(
                          width: 18,
                          height: 18,
                          child: CircularProgressIndicator(
                            strokeWidth: 2,
                            color: Colors.white,
                          ),
                        )
                      : const Text('Submit rating'),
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
    return Scaffold(
      appBar: AppBar(title: const Text('Rate your ride')),
      body: RefreshIndicator(
        onRefresh: _load,
        child: ListView(
          physics: const AlwaysScrollableScrollPhysics(),
          padding: const EdgeInsets.all(AppSpacing.xl),
          children: [
            Text('How was your ride?', style: AppText.heading),
            const SizedBox(height: 4),
            Text(widget.routeLabel, style: AppText.caption),
            const SizedBox(height: AppSpacing.lg),
            if (_error != null) MessageBanner(message: _error!),
            if (_loading && _targets.isEmpty)
              const Padding(
                padding: EdgeInsets.symmetric(vertical: 32),
                child: Center(child: CircularProgressIndicator()),
              )
            else
              ..._targets.map(_card),
          ],
        ),
      ),
    );
  }
}
