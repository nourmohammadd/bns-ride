import 'package:flutter/material.dart';
import '../../core/theme/app_spacing.dart';
import '../../core/widgets/bns_text_field.dart';
import '../../core/widgets/message_banner.dart';
import '../../core/widgets/primary_button.dart';
import '../../models/profile.dart';
import '../../services/api_service.dart';

class EditProfileScreen extends StatefulWidget {
  final Profile profile;

  const EditProfileScreen({super.key, required this.profile});

  @override
  State<EditProfileScreen> createState() => _EditProfileScreenState();
}

class _EditProfileScreenState extends State<EditProfileScreen> {
  late final TextEditingController _name = TextEditingController(
    text: widget.profile.fullName,
  );
  late final TextEditingController _phone = TextEditingController(
    text: widget.profile.phone ?? '',
  );
  bool _loading = false;
  String? _error;

  @override
  void dispose() {
    _name.dispose();
    _phone.dispose();
    super.dispose();
  }

  Future<void> _save() async {
    if (_name.text.trim().length < 2) {
      setState(() => _error = 'Please enter your full name');
      return;
    }
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      final p = await ApiService.updateProfile(
        fullName: _name.text.trim(),
        phone: _phone.text.trim(),
      );
      if (!mounted) return;
      Navigator.pop(context, p);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } catch (_) {
      if (mounted) {
        setState(() => _error = 'Cannot reach the server. Is it running?');
      }
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Edit profile')),
      body: SingleChildScrollView(
        padding: const EdgeInsets.all(AppSpacing.xl),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            BnsTextField(
              label: 'Full name',
              hint: 'Your full name',
              controller: _name,
            ),
            const SizedBox(height: 18),
            BnsTextField(
              label: 'Phone number',
              hint: 'e.g. 0599123456',
              controller: _phone,
              keyboardType: TextInputType.phone,
              textInputAction: TextInputAction.done,
            ),
            const SizedBox(height: 24),
            if (_error != null) MessageBanner(message: _error!),
            PrimaryButton(
              label: 'Save changes',
              onPressed: _save,
              loading: _loading,
            ),
          ],
        ),
      ),
    );
  }
}
