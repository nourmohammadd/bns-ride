import 'dart:convert';
import 'package:http/http.dart' as http;
import '../models/trip.dart';
import 'session_service.dart';
import '../models/university.dart';
import '../models/booking.dart';
import '../models/trip_booking.dart';
import '../models/profile.dart';
import '../models/app_notification.dart';
import '../models/rating_target.dart';
import '../models/chat.dart';
import '../models/driver_verification.dart';

class ApiException implements Exception {
  final String message;
  final String? code;
  final int? statusCode;
  ApiException(this.message, {this.code, this.statusCode});
}

class ApiService {
  // 10.0.2.2 = your computer, as seen from the Android emulator
  static const String baseUrl = 'http://10.0.2.2:8081/api';
  //static const String baseUrl = 'https://kindness-epidermis-runny.ngrok-free.dev/api';

  static Map<String, String> _headers({bool auth = false}) {
    final headers = {'Content-Type': 'application/json'};
    final token = SessionService.current?.token;
    if (auth && token != null) {
      headers['Authorization'] = 'Bearer $token';
    }
    return headers;
  }

  static dynamic _handle(http.Response response) {
    dynamic decoded;
    try {
      decoded = jsonDecode(utf8.decode(response.bodyBytes));
    } catch (_) {}

    if (response.statusCode >= 200 && response.statusCode < 300) {
      return decoded ?? {};
    }

    String message = 'Something went wrong (${response.statusCode})';
    String? code;
    if (decoded is Map<String, dynamic>) {
      message = decoded['error']?.toString() ?? message;
      code = decoded['code']?.toString();
    } else if (response.statusCode == 401) {
      message = 'Your session expired, please log in again';
    } else if (response.statusCode == 403) {
      message = 'You do not have permission to do that';
    }
    throw ApiException(message, code: code, statusCode: response.statusCode);
  }

  static Future<Map<String, dynamic>> _post(
    String path,
    Map<String, dynamic> body, {
    bool auth = false,
  }) async {
    final response = await http
        .post(
          Uri.parse('$baseUrl$path'),
          headers: _headers(auth: auth),
          body: jsonEncode(body),
        )
        .timeout(const Duration(seconds: 15));
    final data = _handle(response);
    return data is Map<String, dynamic> ? data : {};
  }

  static Future<List<dynamic>> _getList(
    String path, {
    bool auth = false,
  }) async {
    final response = await http
        .get(Uri.parse('$baseUrl$path'), headers: _headers(auth: auth))
        .timeout(const Duration(seconds: 15));
    final data = _handle(response);
    return data is List ? data : [];
  }

  static Future<Map<String, dynamic>> commute() async {
    final response = await http
        .get(Uri.parse('$baseUrl/commute'), headers: _headers(auth: true))
        .timeout(const Duration(seconds: 15));
    return _handle(response) as Map<String, dynamic>;
  }

  static Future<Map<String, dynamic>> saveCommute(
    Map<String, dynamic> schedule,
  ) => _post('/commute', schedule, auth: true);

  static Future<List<dynamic>> weeklySuggestions() =>
      _getList('/commute/suggestions', auth: true);

  static Future<Map<String, dynamic>> requestSuggestion(
    Map ride, {
    bool repeat = false,
  }) => _post(repeat ? '/commute/partners' : '/commute/request', {
    'driverId': ride['driverId'],
    'date': ride['date'],
    'inbound': ride['inbound'],
  }, auth: true);

  static Future<List<dynamic>> commutePartners() =>
      _getList('/commute/partners', auth: true);
  static Future<Map<String, dynamic>> stopPartner(int id) =>
      _post('/commute/partners/$id/stop', {}, auth: true);

  // ---------- auth ----------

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
    required int universityId,
  }) {
    return _post('/auth/register', {
      'fullName': fullName,
      'universityEmail': email,
      'password': password,
      'gender': gender,
      'role': role,
      'universityId': universityId,
    });
  }

  static Future<Map<String, dynamic>> verify(String email, String code) {
    return _post('/auth/verify', {'universityEmail': email, 'code': code});
  }

  static Future<Map<String, dynamic>> resend(String email) {
    return _post('/auth/resend', {'universityEmail': email});
  }

  // ---------- trips ----------

  static Future<Map<String, dynamic>> createTrip({
    required int universityId,
    required String direction,
    required String otherLocation,
    required String departureTime,
    required int seats,
    required bool femaleOnly,
  }) {
    return _post('/trips', {
      'universityId': universityId,
      'direction': direction,
      'otherLocation': otherLocation,
      'departureTime': departureTime,
      'seats': seats,
      'femaleOnly': femaleOnly,
    }, auth: true);
  }

  static Future<List<Trip>> myTrips() async {
    final list = await _getList('/trips/mine', auth: true);
    return list.map((e) => Trip.fromJson(e as Map<String, dynamic>)).toList();
  }

  // ---------- universities ----------

  static Future<List<University>> universities() async {
    final list = await _getList('/universities');
    return list
        .map((e) => University.fromJson(e as Map<String, dynamic>))
        .toList();
  }

  // ---------- search & bookings ----------

  static Future<List<Trip>> searchTrips({
    int? universityId,
    String? direction,
    DateTime? date,
  }) async {
    final params = <String, String>{};
    if (universityId != null) params['universityId'] = '$universityId';
    if (direction != null) params['direction'] = direction;
    if (date != null) {
      params['date'] =
          '${date.year}-${date.month.toString().padLeft(2, '0')}-${date.day.toString().padLeft(2, '0')}';
    }
    final query = Uri(queryParameters: params.isEmpty ? null : params).query;
    final path = query.isEmpty ? '/trips/search' : '/trips/search?$query';
    final list = await _getList(path, auth: true);
    return list.map((e) => Trip.fromJson(e as Map<String, dynamic>)).toList();
  }

  static Future<Map<String, dynamic>> bookTrip(int tripId) {
    return _post('/trips/$tripId/book', {}, auth: true);
  }

  static Future<List<Booking>> myBookings() async {
    final list = await _getList('/bookings/mine', auth: true);
    return list
        .map((e) => Booking.fromJson(e as Map<String, dynamic>))
        .toList();
  }

  // ---------- driver: requests ----------

  static Future<List<TripBooking>> tripBookings(int tripId) async {
    final list = await _getList('/trips/$tripId/bookings', auth: true);
    return list
        .map((e) => TripBooking.fromJson(e as Map<String, dynamic>))
        .toList();
  }

  static Future<Map<String, dynamic>> acceptBooking(int bookingId) {
    return _post('/bookings/$bookingId/accept', {}, auth: true);
  }

  static Future<Map<String, dynamic>> rejectBooking(int bookingId) {
    return _post('/bookings/$bookingId/reject', {}, auth: true);
  }

  // ---------- cancellations ----------

  static Future<Map<String, dynamic>> cancelTrip(int tripId) {
    return _post('/trips/$tripId/cancel', {}, auth: true);
  }

  static Future<Map<String, dynamic>> cancelBooking(int bookingId) {
    return _post('/bookings/$bookingId/cancel', {}, auth: true);
  }

  // ---------- profile ----------

  static Map<String, String> get authHeaders => _headers(auth: true);

  static String photoUrl(int userId, int version) =>
      '$baseUrl/users/$userId/photo?v=$version';

  static Future<Profile> profile() async {
    final response = await http
        .get(Uri.parse('$baseUrl/profile'), headers: _headers(auth: true))
        .timeout(const Duration(seconds: 15));
    return Profile.fromJson(_handle(response) as Map<String, dynamic>);
  }

  static Future<Profile> updateProfile({
    required String fullName,
    required String phone,
  }) async {
    final data = await _post('/profile', {
      'fullName': fullName,
      'phone': phone,
    }, auth: true);
    return Profile.fromJson(data);
  }

  static Future<Profile> changeRole(String role) async {
    final data = await _post('/profile/role', {'role': role}, auth: true);
    return Profile.fromJson(data);
  }

  static Future<void> changePassword({
    required String currentPassword,
    required String newPassword,
  }) async {
    await _post('/profile/password', {
      'currentPassword': currentPassword,
      'newPassword': newPassword,
    }, auth: true);
  }

  static Future<Profile> uploadPhoto(String path) async {
    final request = http.MultipartRequest(
      'POST',
      Uri.parse('$baseUrl/profile/photo'),
    );
    request.headers.addAll(_headers(auth: true)..remove('Content-Type'));
    request.files.add(await http.MultipartFile.fromPath('file', path));
    final streamed = await request.send().timeout(const Duration(seconds: 30));
    final response = await http.Response.fromStream(streamed);
    return Profile.fromJson(_handle(response) as Map<String, dynamic>);
  }

  static Future<Profile> removePhoto() async {
    final data = await _post('/profile/photo/delete', {}, auth: true);
    return Profile.fromJson(data);
  }

  // ---------- trip lifecycle ----------

  static Future<Trip> startTrip(int tripId) async {
    final data = await _post('/trips/$tripId/start', {}, auth: true);
    return Trip.fromJson(data);
  }

  static Future<Trip> completeTrip(int tripId) async {
    final data = await _post('/trips/$tripId/complete', {}, auth: true);
    return Trip.fromJson(data);
  }

  static Future<Map<String, dynamic>> setAttendance(
    int bookingId,
    String status,
  ) {
    return _post('/bookings/$bookingId/attendance', {
      'status': status,
    }, auth: true);
  }
  // ---------- notifications ----------

  static Future<List<AppNotification>> notifications() async {
    final list = await _getList('/notifications', auth: true);
    return list
        .map((e) => AppNotification.fromJson(e as Map<String, dynamic>))
        .toList();
  }

  static Future<int> unreadCount() async {
    final response = await http
        .get(
          Uri.parse('$baseUrl/notifications/unread-count'),
          headers: _headers(auth: true),
        )
        .timeout(const Duration(seconds: 10));
    final data = _handle(response);
    return data is Map<String, dynamic> ? (data['count'] as num).toInt() : 0;
  }

  static Future<void> markAllNotificationsRead() async {
    await _post('/notifications/read-all', {}, auth: true);
  }

  static Future<void> markNotificationRead(int id) async {
    await _post('/notifications/$id/read', {}, auth: true);
  }

  // ---------- devices (push) ----------

  static Future<void> registerDevice(String token) async {
    await _post('/devices', {'token': token}, auth: true);
  }

  static Future<void> unregisterDevice(String token) async {
    await _post('/devices/unregister', {'token': token}, auth: true);
  }

  // ---------- ratings ----------

  static Future<List<RatingTarget>> ratingTargets(int tripId) async {
    final list = await _getList('/trips/$tripId/rating-targets', auth: true);
    return list
        .map((e) => RatingTarget.fromJson(e as Map<String, dynamic>))
        .toList();
  }

  static Future<void> submitRating({
    required int tripId,
    required int rateeId,
    required int score,
    String? comment,
  }) async {
    await _post('/trips/$tripId/ratings', {
      'rateeId': rateeId,
      'score': score,
      'comment': comment ?? '',
    }, auth: true);
  }

  // ---------- chat ----------

  static Future<ChatThread> chat(int bookingId, {int after = 0}) async {
    final response = await http
        .get(
          Uri.parse('$baseUrl/bookings/$bookingId/chat?after=$after'),
          headers: _headers(auth: true),
        )
        .timeout(const Duration(seconds: 10));
    return ChatThread.fromJson(_handle(response) as Map<String, dynamic>);
  }
  // ---------- reports ----------

  // reports the other person of a trip; the server works out who that is from the booking
  static Future<Map<String, dynamic>> submitReport({
    required int bookingId,
    required String category,
    String details = '',
  }) => _post('/reports', {
    'bookingId': bookingId,
    'category': category,
    'details': details,
  }, auth: true);

  static Future<ChatMessage> sendMessage(int bookingId, String text) async {
    final data = await _post('/bookings/$bookingId/messages', {
      'text': text,
    }, auth: true);
    return ChatMessage.fromJson(data);
  }

  // ---------- driver verification ----------

  static Future<VerificationSummary> verification() async {
    final response = await http
        .get(
          Uri.parse('$baseUrl/driver/verification'),
          headers: _headers(auth: true),
        )
        .timeout(const Duration(seconds: 15));
    return VerificationSummary.fromJson(
      _handle(response) as Map<String, dynamic>,
    );
  }

  // a one-time camera session, requested right before the camera opens
  static Future<String> documentChallenge(String type) async {
    final data = await _post('/driver/documents/challenge', {
      'type': type,
    }, auth: true);
    return data['token'] as String;
  }

  static Future<VerificationSummary> submitDocument({
    required String type,
    required String token,
    required String filePath,
    required Map<String, String> fields,
  }) async {
    final request = http.MultipartRequest(
      'POST',
      Uri.parse('$baseUrl/driver/documents'),
    );
    request.headers.addAll(_headers(auth: true)..remove('Content-Type'));
    request.fields['type'] = type;
    request.fields['token'] = token;
    request.fields.addAll(fields);
    request.files.add(await http.MultipartFile.fromPath('file', filePath));

    final streamed = await request.send().timeout(const Duration(seconds: 120));
    final response = await http.Response.fromStream(streamed);
    return VerificationSummary.fromJson(
      _handle(response) as Map<String, dynamic>,
    );
  }
}
