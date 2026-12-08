import 'dart:async';
import 'dart:convert';

import 'package:dio/dio.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';

import '../config/env.dart';

/// Tên cookie refresh token mà backend đặt qua `Set-Cookie` (httpOnly).
const refreshCookieName = 'ai_tutor_refresh';

/// Khóa secure storage của refresh token (mobile không có cookie jar).
const refreshTokenStorageKey = 'refresh_token';

const refreshPath = '/api/users/refresh';
const logoutPath = '/api/users/logout';

/// Lấy giá trị cookie refresh token từ header của response.
/// Trả về null khi response không đặt cookie này hoặc đang xóa nó.
String? extractRefreshCookie(Map<String, List<String>> headers) {
  for (final entry in headers.entries) {
    if (entry.key.toLowerCase() != 'set-cookie') continue;
    for (final raw in entry.value) {
      final pair = raw.split(';').first;
      final eq = pair.indexOf('=');
      if (eq <= 0) continue;
      if (pair.substring(0, eq).trim() != refreshCookieName) continue;
      final value = pair.substring(eq + 1).trim();
      return value.isEmpty ? null : value;
    }
  }
  return null;
}

/// Header `Cookie` để gửi refresh token cho `/api/users/refresh|logout`.
Map<String, String> refreshCookieHeader(String refreshToken) => {
  'Cookie': '$refreshCookieName=$refreshToken',
};

/// Thời điểm hết hạn (`exp`) của JWT; null khi không đọc được.
DateTime? jwtExpiry(String? token) {
  if (token == null) return null;
  final parts = token.split('.');
  if (parts.length != 3) return null;
  try {
    final payload = jsonDecode(
      utf8.decode(base64Url.decode(base64Url.normalize(parts[1]))),
    );
    final exp = payload is Map ? payload['exp'] : null;
    if (exp is! num) return null;
    return DateTime.fromMillisecondsSinceEpoch(exp.toInt() * 1000, isUtc: true);
  } catch (_) {
    return null;
  }
}

/// Refresh token bị backend từ chối (hết hạn, đã thu hồi, đăng nhập nơi khác).
class RefreshRejectedException implements Exception {
  const RefreshRejectedException();
}

/// Đổi refresh token lấy JWT mới. Chỉ chạy một lần dù nhiều request cùng
/// gặp 401 (backend xoay vòng refresh token — gọi song song sẽ tự làm hỏng
/// phiên).
class SessionRefresher {
  SessionRefresher(this._storage, {Dio? dio})
    : _dio =
          dio ??
          Dio(
            BaseOptions(
              baseUrl: Env.apiBaseUrl,
              connectTimeout: const Duration(seconds: 15),
              receiveTimeout: const Duration(seconds: 30),
              headers: {'Content-Type': 'application/json; charset=utf-8'},
            ),
          );

  final FlutterSecureStorage _storage;
  final Dio _dio;
  Future<String>? _inFlight;

  /// Gọi khi có JWT mới (để cập nhật session trong bộ nhớ, websocket…).
  void Function(String token)? onTokenRefreshed;

  /// Trả JWT mới. Ném [RefreshRejectedException] khi phải đăng nhập lại;
  /// lỗi mạng được ném nguyên dạng (KHÔNG đăng xuất vì mất mạng).
  Future<String> refresh() {
    return _inFlight ??= _run().whenComplete(() => _inFlight = null);
  }

  Future<String> _run() async {
    final refreshToken = (await _storage.read(
      key: refreshTokenStorageKey,
    ))?.trim();
    if (refreshToken == null || refreshToken.isEmpty) {
      throw const RefreshRejectedException();
    }

    final Response<Map<String, dynamic>> response;
    try {
      response = await _dio.post<Map<String, dynamic>>(
        refreshPath,
        options: Options(headers: refreshCookieHeader(refreshToken)),
      );
    } on DioException catch (e) {
      final status = e.response?.statusCode;
      if (status == 401 || status == 400) {
        throw const RefreshRejectedException();
      }
      rethrow;
    }

    final token = (response.data?['token'] as String?)?.trim();
    if (token == null || token.isEmpty) {
      throw const RefreshRejectedException();
    }
    await _storage.write(key: 'auth_token', value: token);
    final rotated = extractRefreshCookie(response.headers.map);
    if (rotated != null) {
      await _storage.write(key: refreshTokenStorageKey, value: rotated);
    }
    onTokenRefreshed?.call(token);
    return token;
  }
}
