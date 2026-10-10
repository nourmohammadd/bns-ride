import 'dart:convert';
import 'package:http/http.dart' as http;

class ApiException implements Exception {
  final String message;
  ApiException(this.message);
}

class ApiService {
  // 10.0.2.2 = your computer, as seen from the Android emulator
  static const String baseUrl = 'http://10.0.2.2:8081/api';

  static Future<Map<String, dynamic>> login(
    String email,
    String password,
  ) async {
    final response = await http
        .post(
          Uri.parse('$baseUrl/auth/login'),
          headers: {'Content-Type': 'application/json'},
          body: jsonEncode({'universityEmail': email, 'password': password}),
        )
        .timeout(const Duration(seconds: 10));

    final data =
        jsonDecode(utf8.decode(response.bodyBytes)) as Map<String, dynamic>;

    if (response.statusCode == 200) {
      return data;
    }
    throw ApiException(data['error']?.toString() ?? 'Something went wrong');
  }
}
