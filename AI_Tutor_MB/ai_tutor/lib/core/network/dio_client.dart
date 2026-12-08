import 'package:dio/dio.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';

import '../config/env.dart';
import 'session_refresher.dart';

/// Timeout nhận dữ liệu cho API thường (CRUD).
const defaultReceiveTimeout = Duration(seconds: 30);

/// RAG / LLM (review, quiz, …) — chờ lâu hơn CRUD.
const aiReceiveTimeout = Duration(seconds: 120);

/// Chat AI: không giới hạn thời gian chờ (Duration.zero = tắt receive timeout
/// trong dio). LLM local (Ollama trên LAN) có thể trả lời rất chậm; người dùng
/// vẫn dừng được bằng CancelToken.
const aiChatReceiveTimeout = Duration.zero;

/// NVIDIA Magpie synthesis — khớp web `ttsApi.synthesize` timeout 180s.
const ttsReceiveTimeout = Duration(seconds: 180);

/// Đăng nhập / đăng ký — backend cold start có thể chậm.
const authReceiveTimeout = Duration(seconds: 180);

typedef UnauthorizedHandler = Future<void> Function();

/// Khớp web `skipUnauthorizedRedirect`: TTS là optional, 401 không được
/// xóa session chat / đẩy user về login.
const skipUnauthorizedRedirectExtra = 'skipUnauthorizedRedirect';

/// Đánh dấu request đã được gửi lại sau khi làm mới token (tránh lặp vô hạn).
const _authRetriedExtra = 'authRetriedAfterRefresh';

bool _isAuthEndpoint(String path) =>
    path.contains('/api/users/login') ||
    path.contains('/api/users/register') ||
    path.contains(refreshPath) ||
    path.contains(logoutPath);

/// 401 do JWT hết hạn → thử đổi refresh token lấy JWT mới rồi gửi lại request.
bool shouldTryTokenRefresh({
  required int? statusCode,
  required String path,
  Map<String, dynamic>? extra,
}) {
  if (statusCode != 401) return false;
  if (_isAuthEndpoint(path)) return false;
  if (extra?[_authRetriedExtra] == true) return false;
  return true;
}

bool shouldLogoutOnUnauthorized({
  required int? statusCode,
  required String path,
  Map<String, dynamic>? extra,
}) {
  if (statusCode != 401) return false;
  if (_isAuthEndpoint(path)) return false;
  if (extra?[skipUnauthorizedRedirectExtra] == true) return false;
  return true;
}

String normalizeN8nWebhookBase(String value) {
  return '${value.trim().replaceAll(RegExp(r'/+$'), '')}/';
}

String normalizeN8nWorkflowPath(String value) {
  return value.trim().replaceFirst(RegExp(r'^/+'), '');
}

Dio buildDio(
  String baseUrl,
  FlutterSecureStorage storage, {
  Duration receiveTimeout = defaultReceiveTimeout,
  UnauthorizedHandler? onUnauthorized,
  SessionRefresher? refresher,
}) {
  final dio = Dio(
    BaseOptions(
      baseUrl: baseUrl,
      connectTimeout: const Duration(seconds: 15),
      receiveTimeout: receiveTimeout,
      headers: {'Content-Type': 'application/json; charset=utf-8'},
    ),
  );

  dio.interceptors.add(
    InterceptorsWrapper(
      onRequest: (options, handler) async {
        var token = (await storage.read(key: 'auth_token'))?.trim();
        // JWT sắp hết hạn (ví dụ sau khi máy khóa lâu) → làm mới trước khi
        // gửi, để cả n8n (nhận authToken trong body) cũng có token còn hạn.
        if (refresher != null &&
            token != null &&
            token.isNotEmpty &&
            !_isAuthEndpoint(options.path)) {
          final expiry = jwtExpiry(token);
          final soon = DateTime.now().toUtc().add(const Duration(seconds: 30));
          if (expiry != null && expiry.isBefore(soon)) {
            try {
              token = await refresher.refresh();
            } catch (_) {
              // Để request đi tiếp; nếu bị 401 thì onError xử lý.
            }
          }
        }
        if (token != null && token.isNotEmpty) {
          options.headers['Authorization'] = 'Bearer $token';
          final data = options.data;
          if (data is Map<String, dynamic> && data.containsKey('authToken')) {
            options.data = {...data, 'authToken': token};
          }
        }
        handler.next(options);
      },
      onError: (error, handler) async {
        final request = error.requestOptions;
        final status = error.response?.statusCode;
        final mayLogout =
            onUnauthorized != null &&
            shouldLogoutOnUnauthorized(
              statusCode: status,
              path: request.path,
              extra: request.extra,
            );

        if (refresher != null &&
            shouldTryTokenRefresh(
              statusCode: status,
              path: request.path,
              extra: request.extra,
            )) {
          final current = (await storage.read(key: 'auth_token'))?.trim();
          final sentWithCurrent =
              request.headers['Authorization'] == 'Bearer $current';
          // Token đã được làm mới bởi request khác → chỉ cần gửi lại.
          if (current == null || current.isEmpty || sentWithCurrent) {
            try {
              await refresher.refresh();
            } on RefreshRejectedException {
              if (mayLogout) await onUnauthorized();
              return handler.next(error);
            } catch (_) {
              // Lỗi mạng khi làm mới: giữ phiên, chỉ báo lỗi request.
              return handler.next(error);
            }
          }
          final data = request.data;
          final retry = request.copyWith(
            extra: {...request.extra, _authRetriedExtra: true},
            data: data is FormData ? data.clone() : data,
          );
          try {
            return handler.resolve(await dio.fetch<dynamic>(retry));
          } on DioException catch (retryError) {
            return handler.next(retryError);
          }
        }

        if (mayLogout) await onUnauthorized();
        handler.next(error);
      },
    ),
  );

  return dio;
}

/// CRUD thường → Spring Boot REST (:8085)
Dio buildSpringDio(
  FlutterSecureStorage storage, {
  UnauthorizedHandler? onUnauthorized,
  SessionRefresher? refresher,
}) => buildDio(
  Env.apiBaseUrl,
  storage,
  onUnauthorized: onUnauthorized,
  refresher: refresher,
);

/// AI flows → n8n webhook (:5678/webhook)
Dio buildN8nDio(
  FlutterSecureStorage storage, {
  UnauthorizedHandler? onUnauthorized,
  SessionRefresher? refresher,
}) {
  final webhookBase = normalizeN8nWebhookBase(Env.n8nWebhook);
  final dio = buildDio(
    webhookBase,
    storage,
    receiveTimeout: aiReceiveTimeout,
    onUnauthorized: onUnauthorized,
    refresher: refresher,
  );

  // A leading slash makes Dio discard the `/webhook` path from baseUrl.
  // Normalize all n8n feature paths here so every workflow uses one contract.
  dio.interceptors.insert(
    0,
    InterceptorsWrapper(
      onRequest: (options, handler) {
        options.path = normalizeN8nWorkflowPath(options.path);
        handler.next(options);
      },
    ),
  );
  return dio;
}
