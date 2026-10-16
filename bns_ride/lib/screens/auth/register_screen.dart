import 'package:flutter/material.dart';
import '../../core/theme/app_colors.dart';
import '../../core/theme/app_text.dart';
import '../../core/widgets/auth_scaffold.dart';
import '../../core/widgets/bns_text_field.dart';
import '../../core/widgets/message_banner.dart';
import '../../core/widgets/option_selector.dart';
import '../../core/widgets/primary_button.dart';
import '../../models/university.dart';
import '../../services/api_service.dart';
import 'verify_screen.dart';

class RegisterScreen extends StatefulWidget {
  const RegisterScreen({super.key});

  @override
  State<RegisterScreen> createState() => _RegisterScreenState();
}

class _RegisterScreenState extends State<RegisterScreen> {
  final _nameController = TextEditingController();
  final _emailController = TextEditingController();
  final _passwordController = TextEditingController();
  final _confirmController = TextEditingController();

  List<University> _universities = [];
  University? _university;
  bool _loadingUnis = true;
  String? _uniError;

  String _gender = 'female';
  String _role = 'PASSENGER';
  bool _loading = false;
  String? _error;

  @override
  void initState() {
    super.initState();
    _loadUniversities();
  }

  @override
  void dispose() {
    _nameController.dispose();
    _emailController.dispose();
    _passwordController.dispose();
    _confirmController.dispose();
    super.dispose();
  }

  Future<void> _loadUniversities() async {
    setState(() {
      _loadingUnis = true;
      _uniError = null;
    });
    try {
      final list = await ApiService.universities();
      if (!mounted) return;
      setState(() => _universities = list);
    } catch (_) {
      if (mounted) {
        setState(
          () =>
              _uniError = 'Could not load universities. Is the server running?',
        );
      }
    } finally {
      if (mounted) setState(() => _loadingUnis = false);
    }
  }

  String get _emailHint {
    final domains = _university?.emailDomains ?? const <String>[];
    return domains.isEmpty
        ? 'Your university email'
        : '1234567@${domains.first}';
  }

  String? _validate() {
    final name = _nameController.text.trim();
    final email = _emailController.text.trim().toLowerCase();
    final uni = _university;

    if (name.isEmpty) return 'Please enter your full name';
    if (uni == null) return 'Please choose your university';
    if (!uni.emailDomains.any((d) => email.endsWith('@$d'))) {
      return 'Use your ${uni.name} student email (…@${uni.emailDomains.first})';
    }
    if (_passwordController.text.length < 6) {
      return 'Password must be at least 6 characters';
    }
    if (_passwordController.text != _confirmController.text) {
      return 'Passwords do not match';
    }
    return null;
  }

  Future<void> _register() async {
    final problem = _validate();
    if (problem != null) {
      setState(() => _error = problem);
      return;
    }

    final email = _emailController.text.trim().toLowerCase();

    setState(() {
      _loading = true;
      _error = null;
    });

    try {
      await ApiService.register(
        fullName: _nameController.text.trim(),
        email: email,
        password: _passwordController.text,
        gender: _gender,
        role: _role,
        universityId: _university!.id,
      );
      if (!mounted) return;
      Navigator.pushReplacement(
        context,
        MaterialPageRoute(
          builder: (_) => VerifyScreen(email: email, codeJustSent: true),
        ),
      );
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

  Widget _universityPicker() {
    return Column(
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
            child: DropdownButton<int>(
              isExpanded: true,
              value: _university?.id,
              hint: Text(
                _loadingUnis ? 'Loading...' : 'Select your university',
              ),
              items: _universities.map((u) {
                final open = u.emailDomains.isNotEmpty;
                return DropdownMenuItem<int>(
                  value: u.id,
                  enabled: open,
                  child: Text(
                    open ? u.name : '${u.name} (coming soon)',
                    overflow: TextOverflow.ellipsis,
                    style: TextStyle(
                      color: open ? AppColors.textDark : AppColors.textMuted,
                    ),
                  ),
                );
              }).toList(),
              onChanged: (id) {
                setState(() {
                  _university = _universities.firstWhere((u) => u.id == id);
                });
              },
            ),
          ),
        ),
        if (_uniError != null) ...[
          const SizedBox(height: 8),
          MessageBanner(message: _uniError!),
          TextButton(
            onPressed: _loadUniversities,
            child: const Text('Try again'),
          ),
        ],
      ],
    );
  }

  @override
  Widget build(BuildContext context) {
    return AuthScaffold(
      showBack: true,
      subtitle: 'Create your student account',
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const Text('Create account', style: AppText.title),
          const SizedBox(height: 4),
          const Text('Use your university email', style: AppText.subtitle),
          const SizedBox(height: 24),
          BnsTextField(
            label: 'Full name',
            hint: 'Your full name',
            controller: _nameController,
          ),
          const SizedBox(height: 18),
          _universityPicker(),
          const SizedBox(height: 18),
          BnsTextField(
            label: 'University email',
            hint: _emailHint,
            controller: _emailController,
            keyboardType: TextInputType.emailAddress,
          ),
          const SizedBox(height: 18),
          BnsTextField(
            label: 'Password',
            hint: 'At least 6 characters',
            controller: _passwordController,
            isPassword: true,
          ),
          const SizedBox(height: 18),
          BnsTextField(
            label: 'Confirm password',
            hint: 'Repeat your password',
            controller: _confirmController,
            isPassword: true,
            textInputAction: TextInputAction.done,
          ),
          const SizedBox(height: 18),
          OptionSelector(
            label: 'Gender',
            options: const {'female': 'Female', 'male': 'Male'},
            selected: _gender,
            onChanged: (v) => setState(() => _gender = v),
          ),
          const SizedBox(height: 18),
          OptionSelector(
            label: 'I want to join as',
            options: const {'PASSENGER': 'Passenger', 'DRIVER': 'Driver'},
            selected: _role,
            onChanged: (v) => setState(() => _role = v),
          ),
          const SizedBox(height: 24),
          if (_error != null) MessageBanner(message: _error!),
          PrimaryButton(
            label: 'Create account',
            onPressed: _register,
            loading: _loading,
          ),
        ],
      ),
    );
  }
}
