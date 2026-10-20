import 'dart:async';
import 'package:firebase_core/firebase_core.dart';
import 'package:firebase_messaging/firebase_messaging.dart';
import 'api_service.dart';

@pragma('vm:entry-point')
Future<void> firebaseBackgroundHandler(RemoteMessage message) async {
  await Firebase.initializeApp();
}

class PushService {
  static bool _ready = false;
  static String? _token;
  static StreamSubscription<String>? _refreshSub;

  static Future<void> init() async {
    try {
      await Firebase.initializeApp();
      FirebaseMessaging.onBackgroundMessage(firebaseBackgroundHandler);
      _ready = true;
    } catch (_) {}
  }

  // call after login (and when the app opens with a saved session)
  static Future<void> register() async {
    if (!_ready) return;
    try {
      final messaging = FirebaseMessaging.instance;
      await messaging.requestPermission();
      final token = await messaging.getToken();
      if (token == null) return;
      _token = token;
      await ApiService.registerDevice(token);

      _refreshSub ??= messaging.onTokenRefresh.listen((t) async {
        _token = t;
        try {
          await ApiService.registerDevice(t);
        } catch (_) {}
      });
    } catch (_) {}
  }

  // call BEFORE clearing the session on logout
  static Future<void> unregister() async {
    final t = _token;
    _token = null;
    await _refreshSub?.cancel();
    _refreshSub = null;
    if (t == null) return;
    try {
      await ApiService.unregisterDevice(t);
    } catch (_) {}
    try {
      await FirebaseMessaging.instance.deleteToken();
    } catch (_) {}
  }
}
