import 'package:flutter/material.dart';
import 'package:image_picker/image_picker.dart';
import '../../core/theme/app_colors.dart';
import '../../core/theme/app_spacing.dart';
import '../../core/theme/app_text.dart';
import '../../core/utils/format.dart';
import '../../core/widgets/app_card.dart';
import '../../core/widgets/message_banner.dart';
import '../../core/widgets/status_chip.dart';
import '../../core/widgets/user_avatar.dart';
import '../../models/profile.dart';
import '../../services/api_service.dart';
import '../../services/session_service.dart';
import 'change_password_screen.dart';
import 'edit_profile_screen.dart';
import '../verification/verification_screen.dart';

class ProfileScreen extends StatefulWidget {
  final String fullName;
  final String role;
  final Future<void> Function() onLogout;
  final Future<void> Function(String role) onRoleChanged;

  const ProfileScreen({
    super.key,
    required this.fullName,
    required this.role,
    required this.onLogout,
    required this.onRoleChanged,
  });

  @override
  State<ProfileScreen> createState() => _ProfileScreenState();
}

class _ProfileScreenState extends State<ProfileScreen> {
  Profile? _profile;
  bool _loading = true;
  bool _uploading = false;
  String? _error;
  bool _switching = false;

  bool get _isDriver => widget.role == 'DRIVER';

  @override
  void initState() {
    super.initState();
    _load();
  }

  void _snack(String text) {
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(text)));
  }

  Future<void> _fail(ApiException e) async {
    if (e.statusCode == 401) {
      await widget.onLogout();
      return;
    }
    if (mounted) _snack(e.message);
  }

  Future<void> _load() async {
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      final p = await ApiService.profile();
      if (!mounted) return;
      setState(() => _profile = p);
    } on ApiException catch (e) {
      if (e.statusCode == 401) {
        await widget.onLogout();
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

  Future<void> _photoSheet() async {
    final action = await showModalBottomSheet<String>(
      context: context,
      builder: (ctx) => SafeArea(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            ListTile(
              leading: const Icon(Icons.photo_library_outlined),
              title: const Text('Choose from gallery'),
              onTap: () => Navigator.pop(ctx, 'gallery'),
            ),
            ListTile(
              leading: const Icon(Icons.photo_camera_outlined),
              title: const Text('Take a photo'),
              onTap: () => Navigator.pop(ctx, 'camera'),
            ),
            if (_profile?.hasPhoto == true)
              ListTile(
                leading: const Icon(
                  Icons.delete_outline_rounded,
                  color: AppColors.error,
                ),
                title: const Text(
                  'Remove photo',
                  style: TextStyle(color: AppColors.error),
                ),
                onTap: () => Navigator.pop(ctx, 'remove'),
              ),
          ],
        ),
      ),
    );
    if (action == 'gallery') {
      await _setPhoto(ImageSource.gallery);
    } else if (action == 'camera') {
      await _setPhoto(ImageSource.camera);
    } else if (action == 'remove') {
      await _removePhoto();
    }
  }

  Future<void> _setPhoto(ImageSource source) async {
    final picked = await ImagePicker().pickImage(
      source: source,
      maxWidth: 1600,
      imageQuality: 85,
    );
    if (picked == null) return;
    setState(() => _uploading = true);
    try {
      final p = await ApiService.uploadPhoto(picked.path);
      if (!mounted) return;
      setState(() => _profile = p);
    } on ApiException catch (e) {
      await _fail(e);
    } catch (_) {
      if (mounted) _snack('Could not upload the photo');
    } finally {
      if (mounted) setState(() => _uploading = false);
    }
  }

  Future<void> _removePhoto() async {
    setState(() => _uploading = true);
    try {
      final p = await ApiService.removePhoto();
      if (!mounted) return;
      setState(() => _profile = p);
    } on ApiException catch (e) {
      await _fail(e);
    } catch (_) {
      if (mounted) _snack('Could not remove the photo');
    } finally {
      if (mounted) setState(() => _uploading = false);
    }
  }

  Future<void> _edit() async {
    final p = _profile;
    if (p == null) return;
    final updated = await Navigator.push<Profile>(
      context,
      MaterialPageRoute(builder: (_) => EditProfileScreen(profile: p)),
    );
    if (updated == null || !mounted) return;
    setState(() => _profile = updated);
    final s = SessionService.current;
    if (s != null) {
      await SessionService.save(
        token: s.token,
        fullName: updated.fullName,
        role: s.role,
      );
    }
    if (mounted) _snack('Profile updated');
  }

  Future<void> _switchRole() async {
    final target = _isDriver ? 'PASSENGER' : 'DRIVER';
    final ok = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: Text(_isDriver ? 'Switch to passenger?' : 'Switch to driver?'),
        content: Text(
          _isDriver
              ? 'You will stop offering rides and can book rides instead. Your upcoming trips must be finished or cancelled first.'
              : 'You can post trips once your driver documents are verified. Your current bookings must be finished or cancelled first.',
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(ctx, false),
            child: const Text('Cancel'),
          ),
          TextButton(
            onPressed: () => Navigator.pop(ctx, true),
            child: const Text('Switch'),
          ),
        ],
      ),
    );
    if (ok != true) return;
    setState(() => _switching = true);
    try {
      final p = await ApiService.changeRole(target);
      final s = SessionService.current;
      if (s != null) {
        await SessionService.save(
          token: s.token,
          fullName: p.fullName,
          role: p.role,
        );
      }
      if (!mounted) return;
      await widget.onRoleChanged(p.role);
    } on ApiException catch (e) {
      await _fail(e);
    } catch (_) {
      if (mounted) _snack('Cannot reach the server');
    } finally {
      if (mounted) setState(() => _switching = false);
    }
  }

  Future<void> _confirmLogout() async {
    final ok = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: const Text('Log out?'),
        content: const Text('You will need to sign in again.'),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(ctx, false),
            child: const Text('Stay'),
          ),
          TextButton(
            onPressed: () => Navigator.pop(ctx, true),
            child: const Text(
              'Log out',
              style: TextStyle(color: AppColors.error),
            ),
          ),
        ],
      ),
    );
    if (ok == true) await widget.onLogout();
  }

  Widget _header(Profile p) {
    return AppCard(
      child: Column(
        children: [
          const SizedBox(height: 4),
          Stack(
            children: [
              UserAvatar(
                userId: p.id,
                hasPhoto: p.hasPhoto,
                version: p.photoVersion,
                name: p.fullName,
                size: 104,
              ),
              if (_uploading)
                Positioned.fill(
                  child: ClipOval(
                    child: Container(
                      color: Colors.black38,
                      child: const Center(
                        child: CircularProgressIndicator(color: Colors.white),
                      ),
                    ),
                  ),
                ),
              Positioned(
                right: 0,
                bottom: 0,
                child: GestureDetector(
                  onTap: _uploading ? null : _photoSheet,
                  child: Container(
                    width: 34,
                    height: 34,
                    decoration: BoxDecoration(
                      color: AppColors.primary,
                      shape: BoxShape.circle,
                      border: Border.all(color: Colors.white, width: 2),
                    ),
                    child: const Icon(
                      Icons.photo_camera_rounded,
                      size: 17,
                      color: Colors.white,
                    ),
                  ),
                ),
              ),
            ],
          ),
          const SizedBox(height: 14),
          Text(p.fullName, textAlign: TextAlign.center, style: AppText.heading),
          if (p.universityName != null) ...[
            const SizedBox(height: 4),
            Text(p.universityName!, style: AppText.caption),
          ],
          const SizedBox(height: 12),
          Wrap(
            spacing: 8,
            runSpacing: 8,
            alignment: WrapAlignment.center,
            children: [
              StatusChip(
                label: _isDriver ? 'Driver' : 'Passenger',
                kind: ChipKind.success,
              ),
              StatusChip(
                label: p.ratingAverage != null
                    ? '${p.ratingAverage!.toStringAsFixed(1)} · ${p.ratingCount} ratings'
                    : (p.ratingCount == 0
                          ? 'New · no ratings yet'
                          : '${p.ratingCount} rating${p.ratingCount == 1 ? '' : 's'}'),
                kind: ChipKind.warning,
                icon: Icons.star_rounded,
              ),
              if (p.verified)
                const StatusChip(
                  label: 'Verified student',
                  kind: ChipKind.success,
                ),
            ],
          ),
        ],
      ),
    );
  }

  Widget _stat(String value, String label) {
    return Expanded(
      child: AppCard(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              value,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: const TextStyle(
                fontSize: 20,
                fontWeight: FontWeight.w800,
                color: AppColors.textDark,
              ),
            ),
            const SizedBox(height: 2),
            Text(label, style: AppText.caption),
          ],
        ),
      ),
    );
  }

  Widget _info(IconData icon, String label, String value) {
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 14),
      child: Row(
        children: [
          Icon(icon, size: 20, color: AppColors.textMuted),
          const SizedBox(width: 12),
          Text(label, style: AppText.body),
          const SizedBox(width: 12),
          Expanded(
            child: Text(
              value,
              textAlign: TextAlign.end,
              overflow: TextOverflow.ellipsis,
              style: AppText.caption,
            ),
          ),
        ],
      ),
    );
  }

  Widget _action(IconData icon, String label, VoidCallback onTap) {
    return InkWell(
      onTap: onTap,
      child: Padding(
        padding: const EdgeInsets.symmetric(vertical: 14),
        child: Row(
          children: [
            Icon(icon, size: 20, color: AppColors.primary),
            const SizedBox(width: 12),
            Expanded(child: Text(label, style: AppText.body)),
            const Icon(Icons.chevron_right_rounded, color: AppColors.textMuted),
          ],
        ),
      ),
    );
  }

  String _gender(String g) =>
      g.isEmpty ? '—' : g[0].toUpperCase() + g.substring(1).toLowerCase();

  Widget _content(Profile p) {
    final since = p.memberSince == null
        ? '—'
        : formatDate(DateTime.parse(p.memberSince!));

    return ListView(
      padding: const EdgeInsets.all(AppSpacing.xl),
      children: [
        _header(p),
        const SizedBox(height: AppSpacing.lg),
        Row(
          children: [
            _stat('${p.count}', _isDriver ? 'Trips posted' : 'Rides booked'),
            const SizedBox(width: AppSpacing.md),
            _stat(since, 'Member since'),
          ],
        ),
        const SizedBox(height: AppSpacing.lg),
        AppCard(
          padding: const EdgeInsets.symmetric(horizontal: AppSpacing.lg),
          child: Column(
            children: [
              _info(
                Icons.school_outlined,
                'University',
                p.universityName ?? '—',
              ),
              const Divider(height: 1),
              _info(Icons.mail_outline_rounded, 'Email', p.universityEmail),
              const Divider(height: 1),
              _info(
                Icons.phone_outlined,
                'Phone',
                (p.phone == null || p.phone!.isEmpty) ? 'Not added' : p.phone!,
              ),
              const Divider(height: 1),
              _info(Icons.person_outline_rounded, 'Gender', _gender(p.gender)),
            ],
          ),
        ),
        const SizedBox(height: AppSpacing.lg),
        AppCard(
          padding: const EdgeInsets.symmetric(horizontal: AppSpacing.lg),
          child: Column(
            children: [
              _action(Icons.edit_outlined, 'Edit profile', _edit),
              const Divider(height: 1),
              _action(
                _isDriver
                    ? Icons.directions_walk_rounded
                    : Icons.directions_car_outlined,
                _isDriver ? 'Switch to passenger' : 'Switch to driver',
                _switching ? () {} : _switchRole,
              ),
              if (_isDriver) ...[
                const Divider(height: 1),
                _action(
                  Icons.verified_user_outlined,
                  'Driver verification',
                  () => Navigator.push(
                    context,
                    MaterialPageRoute(
                      builder: (_) => const VerificationScreen(),
                    ),
                  ),
                ),
              ],
              const Divider(height: 1),
              _action(
                Icons.lock_outline_rounded,
                'Change password',
                () => Navigator.push(
                  context,
                  MaterialPageRoute(
                    builder: (_) => const ChangePasswordScreen(),
                  ),
                ),
              ),
            ],
          ),
        ),
        const SizedBox(height: AppSpacing.xxl),
        SizedBox(
          width: double.infinity,
          height: 50,
          child: OutlinedButton.icon(
            onPressed: _confirmLogout,
            icon: const Icon(Icons.logout_rounded),
            label: const Text('Log out'),
            style: OutlinedButton.styleFrom(
              foregroundColor: AppColors.error,
              side: const BorderSide(color: AppColors.error),
            ),
          ),
        ),
      ],
    );
  }

  @override
  Widget build(BuildContext context) {
    final p = _profile;

    Widget body;
    if (p != null) {
      body = RefreshIndicator(onRefresh: _load, child: _content(p));
    } else if (_loading) {
      body = const Center(child: CircularProgressIndicator());
    } else {
      body = ListView(
        padding: const EdgeInsets.all(AppSpacing.xl),
        children: [
          MessageBanner(message: _error ?? 'Could not load your profile'),
          TextButton(onPressed: _load, child: const Text('Try again')),
        ],
      );
    }

    return Scaffold(
      appBar: AppBar(title: const Text('Profile')),
      body: body,
    );
  }
}
