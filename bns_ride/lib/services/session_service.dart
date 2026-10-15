import 'package:flutter_secure_storage/flutter_secure_storage.dart';

class Session {
  final String token;
  final String fullName;
  final String role;

  const Session({
    required this.token,
    required this.fullName,
    required this.role,
  });
}

class SessionService {
  static const _storage = FlutterSecureStorage();
  static Session? current;

  static Future<void> save({
    required String token,
    required String fullName,
    required String role,
  }) async {
    current = Session(token: token, fullName: fullName, role: role);
    try {
      await _storage.write(key: 'token', value: token);
      await _storage.write(key: 'fullName', value: fullName);
      await _storage.write(key: 'role', value: role);
    } catch (_) {}
  }

  static Future<Session?> load() async {
    try {
      final token = await _storage.read(key: 'token');
      final name = await _storage.read(key: 'fullName');
      final role = await _storage.read(key: 'role');
      if (token == null || name == null || role == null) return null;
      current = Session(token: token, fullName: name, role: role);
      return current;
    } catch (_) {
      return null;
    }
  }

  static Future<void> clear() async {
    current = null;
    try {
      await _storage.deleteAll();
    } catch (_) {}
  }
}
