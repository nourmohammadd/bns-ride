import 'package:flutter/material.dart';
import '../../core/theme/app_colors.dart';
import '../../core/theme/app_text.dart';
import '../../core/widgets/auth_scaffold.dart';
import '../../core/widgets/bns_text_field.dart';
import '../../core/widgets/message_banner.dart';
import '../../core/widgets/primary_button.dart';
import '../../services/api_service.dart';
import 'login_screen.dart';

class ForgotPasswordScreen extends StatefulWidget {
  final String? initialEmail;

  const ForgotPasswordScreen({super.key, this.initialEmail});

  @override
  State<ForgotPasswordScreen> createState() => _ForgotPasswordScreenState();
}

class _ForgotPasswordScreenState extends State<ForgotPasswordScreen> {
  late final TextEditingController _emailController = TextEditingController(
    text: widget.initialEmail ?? '',
  );
  final _codeController = TextEditingController();
  final _passwordController = TextEditingController();

  bool _codeSent = false;
  bool _loading = false;
  String? _error;
  String? _info;

  @override
  void dispose() {
    _emailController.dispose();
    _codeController.dispose();
    _passwordController.dispose();
    super.dispose();
  }

  Future<void> _sendCode() async {
    final email = _emailController.text.trim();
    if (email.isEmpty) {
      setState(() {
        _error = 'Enter your university email';
        _info = null;
      });
      return;
    }

    setState(() {
      _loading = true;
      _error = null;
      _info = null;
    });

    try {
      await ApiService.forgotPassword(email);
      if (!mounted) return;
      setState(() {
        _codeSent = true;
        _info = 'If the account exists, a 6-digit code was sent to your email';
      });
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

  Future<void> _reset() async {
    final email = _emailController.text.trim();
    final code = _codeController.text.trim();
    final password = _passwordController.text;

    if (code.length != 6) {
      setState(() {
        _error = 'Enter the 6-digit code';
        _info = null;
      });
      return;
    }
    if (password.length < 6) {
      setState(() {
        _error = 'Password must be at least 6 characters';
        _info = null;
      });
      return;
    }

    setState(() {
      _loading = true;
      _error = null;
      _info = null;
    });

    try {
      await ApiService.resetPassword(email, code, password);
      if (!mounted) return;
      Navigator.pushAndRemoveUntil(
        context,
        MaterialPageRoute(
          builder: (_) => LoginScreen(
            initialEmail: email,
            notice: 'Password changed. You can now log in.',
          ),
        ),
        (route) => false,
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

  @override
  Widget build(BuildContext context) {
    return AuthScaffold(
      showBack: true,
      subtitle: 'Password reset',
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const Text('Reset your password', style: AppText.title),
          const SizedBox(height: 8),
          Text(
            _codeSent
                ? 'Enter the code we sent and choose a new password'
                : 'Enter your university email and we will send you a code',
            style: AppText.subtitle,
          ),
          const SizedBox(height: 24),
          BnsTextField(
            label: 'University email',
            hint: 'Your university email',
            controller: _emailController,
            keyboardType: TextInputType.emailAddress,
            textInputAction: _codeSent
                ? TextInputAction.next
                : TextInputAction.done,
            onSubmitted: _codeSent ? null : (_) => _sendCode(),
          ),
          if (_codeSent) ...[
            const SizedBox(height: 18),
            BnsTextField(
              label: '6-digit code',
              hint: 'Code from your email',
              controller: _codeController,
              keyboardType: TextInputType.number,
            ),
            const SizedBox(height: 18),
            BnsTextField(
              label: 'New password',
              hint: 'At least 6 characters',
              controller: _passwordController,
              isPassword: true,
              textInputAction: TextInputAction.done,
              onSubmitted: (_) => _reset(),
            ),
          ],
          const SizedBox(height: 20),
          if (_error != null) MessageBanner(message: _error!),
          if (_info != null) MessageBanner(message: _info!, isError: false),
          PrimaryButton(
            label: _codeSent ? 'Change password' : 'Send code',
            onPressed: _codeSent ? _reset : _sendCode,
            loading: _loading,
          ),
          if (_codeSent)
            Center(
              child: TextButton(
                onPressed: _loading ? null : _sendCode,
                child: const Text(
                  'Send a new code',
                  style: TextStyle(
                    color: AppColors.primary,
                    fontWeight: FontWeight.w700,
                  ),
                ),
              ),
            ),
        ],
      ),
    );
  }
}
