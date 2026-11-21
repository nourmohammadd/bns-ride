import 'dart:io';
import 'package:flutter/material.dart';
import 'package:image_picker/image_picker.dart';
import '../../core/theme/app_colors.dart';
import '../../core/theme/app_spacing.dart';
import '../../core/theme/app_text.dart';
import '../../core/utils/format.dart';
import '../../core/widgets/app_card.dart';
import '../../core/widgets/bns_text_field.dart';
import '../../core/widgets/message_banner.dart';
import '../../core/widgets/primary_button.dart';
import '../../models/driver_verification.dart';
import '../../services/api_service.dart';
import '../../services/session_service.dart';
import '../auth/login_screen.dart';
import 'package:flutter/foundation.dart' show kDebugMode;

class DocumentScreen extends StatefulWidget {
  // VEHICLE_LICENSE or DRIVING_LICENSE
  final String type;
  final DocState? current;

  const DocumentScreen({super.key, required this.type, this.current});

  @override
  State<DocumentScreen> createState() => _DocumentScreenState();
}

class _DocumentScreenState extends State<DocumentScreen> {
  final _number = TextEditingController();
  final _family = TextEditingController(); // license field 1
  final _given = TextEditingController(); // license field 2
  final _make = TextEditingController();
  final _model = TextEditingController();
  final _year = TextEditingController();
  final _color = TextEditingController();
  final _seats = TextEditingController();

  XFile? _photo;
  String? _token;
  DateTime? _expiry;
  bool _capturing = false;
  bool _loading = false;
  String? _error;

  bool get _isVehicle => widget.type == 'VEHICLE_LICENSE';

  @override
  void initState() {
    super.initState();
    final c = widget.current;
    if (_isVehicle && c != null && c.submitted) {
      _number.text = c.plateNumber ?? '';
      _make.text = c.vehicleMake ?? '';
      _model.text = c.vehicleModel ?? '';
      _year.text = c.vehicleYear?.toString() ?? '';
      _color.text = c.vehicleColor ?? '';
      _seats.text = c.vehicleSeats == null ? '' : '${c.vehicleSeats! - 1}';
    }
  }

  @override
  void dispose() {
    _number.dispose();
    _family.dispose();
    _given.dispose();
    _make.dispose();
    _model.dispose();
    _year.dispose();
    _color.dispose();
    _seats.dispose();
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

  // gallery is never offered: the photo has to be taken now, inside a camera session from the server
  Future<void> _capture([ImageSource source = ImageSource.camera]) async {
    setState(() {
      _capturing = true;
      _error = null;
    });
    try {
      final token = await ApiService.documentChallenge(widget.type);
      final picked = await ImagePicker().pickImage(
        source: source,
        maxWidth: 2000,
        maxHeight: 2000,
        imageQuality: 90,
        preferredCameraDevice: CameraDevice.rear,
      );
      if (picked == null || !mounted) return;
      setState(() {
        _photo = picked;
        _token = token;
      });
    } on ApiException catch (e) {
      if (e.statusCode == 401) {
        await _goToLogin();
        return;
      }
      if (mounted) setState(() => _error = e.message);
    } catch (_) {
      if (mounted) setState(() => _error = 'Could not open the camera');
    } finally {
      if (mounted) setState(() => _capturing = false);
    }
  }

  Future<void> pickExpiry() async {
    final now = DateTime.now();
    final today = DateTime(now.year, now.month, now.day);
    final picked = await showDatePicker(
      context: context,
      initialDate: _expiry ?? today.add(const Duration(days: 365)),
      firstDate: today,
      lastDate: DateTime(now.year + 15, now.month, now.day),
      helpText: _isVehicle
          ? 'Expiry date on the document'
          : 'Expiry date (field 4b on the license)',
    );
    if (picked != null) setState(() => _expiry = picked);
  }

  String date(DateTime d) => '${d.year}-${two(d.month)}-${two(d.day)}';

  String? validate() {
    if (_photo == null || _token == null) {
      return 'Take a photo of the document first';
    }
    if (_expiry == null) {
      return 'Choose the expiry date printed on the document';
    }
    if (_number.text.trim().isEmpty) {
      return _isVehicle ? 'Enter the plate number' : 'Enter the license number';
    }
    if (!_isVehicle) {
      final namePart = RegExp(r"^[A-Za-z][A-Za-z '\-]{1,39}$");
      if (!namePart.hasMatch(_family.text.trim())) {
        return 'Enter the family name as printed in English on the license (field 1)';
      }
      if (!namePart.hasMatch(_given.text.trim())) {
        return 'Enter the given name as printed in English on the license (field 2)';
      }
    }
    if (_isVehicle) {
      if (_make.text.trim().isEmpty || _model.text.trim().isEmpty) {
        return 'Enter the vehicle make and model';
      }
      if (_year.text.trim().isEmpty) return 'Enter the vehicle year';
      final p = int.tryParse(_seats.text.trim());
      if (p == null || p < 1 || p > 8) {
        return 'Enter the passenger seats printed on the license (1 to 8)';
      }
    }
    return null;
  }

  Future<void> submit() async {
    final problem = validate();
    if (problem != null) {
      setState(() => _error = problem);
      return;
    }

    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      final fields = <String, String>{'expiryDate': date(_expiry!)};
      if (_isVehicle) {
        fields.addAll({
          'plateNumber': _number.text.trim(),
          'vehicleMake': _make.text.trim(),
          'vehicleModel': _model.text.trim(),
          'vehicleYear': _year.text.trim(),
          'vehicleColor': _color.text.trim(),
          'vehicleSeats': '${int.parse(_seats.text.trim()) + 1}',
        });
      } else {
        fields['documentNumber'] = _number.text.trim();
        fields['familyName'] = _family.text.trim();
        fields['givenName'] = _given.text.trim();
      }

      final summary = await ApiService.submitDocument(
        type: widget.type,
        token: _token!,
        filePath: _photo!.path,
        fields: fields,
      );
      if (!mounted) return;

      final state = _isVehicle ? summary.vehicle : summary.license;

      final underReview =
          state.status == 'NEEDS_REVIEW' ||
          state.pendingStatus == 'NEEDS_REVIEW';

      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text(
            underReview
                ? 'Sent. We will notify you after the review'
                : 'Document accepted',
          ),
        ),
      );
      Navigator.pop(context, true);
    } on ApiException catch (e) {
      if (e.statusCode == 401) {
        await _goToLogin();
        return;
      }
      if (!mounted) return;
      final lower = e.message.toLowerCase();
      setState(() {
        _error = e.message;
        // anything wrong with the photo or the camera session means a new photo
        if (lower.contains('photo') || lower.contains('camera')) {
          _photo = null;
          _token = null;
        }
      });
    } catch (_) {
      if (mounted) {
        setState(() => _error = 'Cannot reach the server. Is it running?');
      }
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  Widget photoArea() {
    if (_photo == null) {
      return AppCard(
        child: Column(
          children: [
            const SizedBox(height: 6),
            Container(
              width: 64,
              height: 64,
              decoration: const BoxDecoration(
                color: AppColors.infoBg,
                shape: BoxShape.circle,
              ),
              child: const Icon(
                Icons.photo_camera_outlined,
                size: 30,
                color: AppColors.primary,
              ),
            ),
            const SizedBox(height: 12),
            Text(
              _isVehicle
                  ? 'Photograph your vehicle license'
                  : 'Photograph your driving license',
              style: AppText.cardTitle,
              textAlign: TextAlign.center,
            ),
            const SizedBox(height: 6),
            Text(
              'Lay it flat, in good light, with all four corners visible and no glare. Photos from the gallery are not accepted.',
              style: AppText.caption,
              textAlign: TextAlign.center,
            ),
            const SizedBox(height: 14),
            SizedBox(
              width: double.infinity,
              height: 48,
              child: FilledButton.icon(
                onPressed: _capturing ? null : _capture,
                icon: _capturing
                    ? const SizedBox(
                        width: 18,
                        height: 18,
                        child: CircularProgressIndicator(
                          strokeWidth: 2,
                          color: Colors.white,
                        ),
                      )
                    : const Icon(Icons.photo_camera_rounded),
                label: const Text('Open camera'),
              ),
            ),
            if (kDebugMode)
              TextButton(
                onPressed: _capturing
                    ? null
                    : () => _capture(ImageSource.gallery),
                child: const Text('Debug only: pick from gallery'),
              ),
          ],
        ),
      );
    }

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        ClipRRect(
          borderRadius: BorderRadius.circular(14),
          child: Image.file(
            File(_photo!.path),
            width: double.infinity,
            height: 210,
            fit: BoxFit.cover,
          ),
        ),
        const SizedBox(height: 8),
        Row(
          children: [
            Expanded(
              child: Text(
                'Send it within 10 minutes of taking the photo.',
                style: AppText.caption,
              ),
            ),
            TextButton.icon(
              onPressed: _capturing ? null : _capture,
              icon: const Icon(Icons.refresh_rounded, size: 18),
              label: const Text('Retake'),
            ),
          ],
        ),
      ],
    );
  }

  Widget expiryField() {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text('EXPIRY DATE', style: AppText.fieldLabel),
        const SizedBox(height: 8),
        Material(
          color: AppColors.field,
          borderRadius: BorderRadius.circular(14),
          child: InkWell(
            onTap: pickExpiry,
            borderRadius: BorderRadius.circular(14),
            child: Padding(
              padding: const EdgeInsets.symmetric(horizontal: 18, vertical: 18),
              child: Row(
                children: [
                  const Icon(
                    Icons.calendar_today_outlined,
                    size: 18,
                    color: AppColors.primary,
                  ),
                  const SizedBox(width: 10),
                  Text(
                    _expiry == null
                        ? 'Choose the date printed on the document'
                        : formatDate(_expiry!),
                    style: TextStyle(
                      fontSize: 15,
                      color: _expiry == null
                          ? AppColors.textMuted
                          : AppColors.textDark,
                    ),
                  ),
                ],
              ),
            ),
          ),
        ),
      ],
    );
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        title: Text(_isVehicle ? 'Vehicle license' : 'Driving license'),
      ),
      body: SingleChildScrollView(
        padding: const EdgeInsets.all(AppSpacing.xl),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            photoArea(),
            const SizedBox(height: 20),
            BnsTextField(
              label: _isVehicle ? 'Plate number' : 'License number',
              hint: _isVehicle
                  ? 'As printed on the vehicle license'
                  : 'The number next to "5." on the license',
              controller: _number,
            ),
            const SizedBox(height: 16),
            if (!_isVehicle) ...[
              BnsTextField(
                label: 'Family name (field 1)',
                hint: 'In English, as printed on the license',
                controller: _family,
              ),
              const SizedBox(height: 16),
              BnsTextField(
                label: 'Given name (field 2)',
                hint: 'In English, as printed on the license',
                controller: _given,
              ),
              const SizedBox(height: 16),
            ],
            if (_isVehicle) ...[
              BnsTextField(
                label: 'Make',
                hint: 'e.g. Volkswagen',
                controller: _make,
              ),
              const SizedBox(height: 16),
              BnsTextField(
                label: 'Model',
                hint: 'e.g. Golf',
                controller: _model,
              ),
              const SizedBox(height: 16),
              Row(
                children: [
                  Expanded(
                    child: BnsTextField(
                      label: 'Year',
                      hint: 'e.g. 2016',
                      controller: _year,
                      keyboardType: TextInputType.number,
                    ),
                  ),
                  const SizedBox(width: 12),
                  Expanded(
                    child: BnsTextField(
                      label: 'Seats',
                      hint: 'With the driver',
                      controller: _seats,
                      keyboardType: TextInputType.number,
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 16),
              BnsTextField(
                label: 'Color (optional)',
                hint: 'e.g. Black',
                controller: _color,
                textInputAction: TextInputAction.done,
              ),
              const SizedBox(height: 16),
            ],
            expiryField(),
            const SizedBox(height: 24),
            if (_error != null) MessageBanner(message: _error!),
            PrimaryButton(
              label: 'Send for verification',
              onPressed: submit,
              loading: _loading,
            ),
          ],
        ),
      ),
    );
  }
}
