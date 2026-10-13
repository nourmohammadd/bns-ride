import 'dart:convert';
import 'package:http/http.dart' as http;

class ApiException implements Exception {
  final String message;
  final String? code;
  ApiException(this.message, {this.code});
}

class ApiService {
  // 10.0.2.2 = your computer, as seen from the Android emulator
  static const String baseUrl = 'http://10.0.2.2:8081/api';

  static Future<Map<String, dynamic>> _post(
    String path,
    Map<String, dynamic> body,
  ) async {
    final response = await http
        .post(
          Uri.parse('$baseUrl$path'),
          headers: {'Content-Type': 'application/json'},
          body: jsonEncode(body),
        )
        .timeout(const Duration(seconds: 15));

    Map<String, dynamic> data = {};
    try {
      final decoded = jsonDecode(utf8.decode(response.bodyBytes));
      if (decoded is Map<String, dynamic>) data = decoded;
    } catch (_) {}

    if (response.statusCode >= 200 && response.statusCode < 300) {
      return data;
    }
    throw ApiException(
      data['error']?.toString() ??
          'Something went wrong (${response.statusCode})',
      code: data['code']?.toString(),
    );
  }

  static Future<Map<String, dynamic>> login(String email, String password) {
    return _post('/auth/login', {
      'universityEmail': email,
      'password': password,
    });
  }

  static Future<Map<String, dynamic>> register({
    required String fullName,
    required String email,
    required String password,
    required String gender,
    required String role,
  }) {
    return _post('/auth/register', {
      'fullName': fullName,
      'universityEmail': email,
      'password': password,
      'gender': gender,
      'role': role,
    });
  }

  static Future<Map<String, dynamic>> verify(String email, String code) {
    return _post('/auth/verify', {'universityEmail': email, 'code': code});
  }

  static Future<Map<String, dynamic>> resend(String email) {
    return _post('/auth/resend', {'universityEmail': email});
  }
}
