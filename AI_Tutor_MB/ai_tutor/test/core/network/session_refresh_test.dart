import 'dart:convert';
import 'dart:typed_data';

import 'package:ai_tutor/core/network/dio_client.dart';
import 'package:ai_tutor/core/network/session_refresher.dart';
import 'package:dio/dio.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';

typedef _Handler = ResponseBody Function(RequestOptions options);

/// Adapter giả: trả response theo handler, ghi lại các request đã gửi.
class _FakeAdapter implements HttpClientAdapter {
  _FakeAdapter(this.handler);

  final _Handler handler;
  final requests = <RequestOptions>[];

  @override
  Future<ResponseBody> fetch(
    RequestOptions options,
    Stream<Uint8List>? requestStream,
    Future<void>? cancelFuture,
  ) async {
    requests.add(options);
    return handler(options);
  }

  @override
  void close({bool force = false}) {}
}

ResponseBody _json(
  int status,
  Object body, {
  Map<String, List<String>> headers = const {},
}) {
  return ResponseBody.fromString(
    jsonEncode(body),
    status,
    headers: {
      Headers.contentTypeHeader: [Headers.jsonContentType],
      ...headers,
    },
  );
}

/// JWT giả (chữ ký không được kiểm tra phía client).
String _jwt(DateTime exp) {
  String part(Object value) =>
      base64Url.encode(utf8.encode(jsonEncode(value))).replaceAll('=', '');
  return '${part({'alg': 'HS256'})}.'
      '${part({'exp': exp.millisecondsSinceEpoch ~/ 1000})}.sig';
}

void main() {
  test('extractRefreshCookie reads the rotated refresh token', () {
    expect(
      extractRefreshCookie({
        'set-cookie': [
          'other=1; Path=/',
          'ai_tutor_refresh=abc123; Path=/api/users; Max-Age=2592000; HttpOnly',
        ],
      }),
      'abc123',
    );
    expect(
      extractRefreshCookie({
        'set-cookie': ['ai_tutor_refresh=; Path=/api/users; Max-Age=0'],
      }),
      isNull,
    );
    expect(extractRefreshCookie(const {}), isNull);
  });

  test('jwtExpiry decodes exp and ignores malformed tokens', () {
    final exp = DateTime.utc(2030, 1, 1, 12);
    expect(jwtExpiry(_jwt(exp)), exp);
    expect(jwtExpiry('not-a-jwt'), isNull);
    expect(jwtExpiry(null), isNull);
  });

  test('token refresh is attempted once and never for auth endpoints', () {
    expect(
      shouldTryTokenRefresh(statusCode: 401, path: '/api/ai/conversations'),
      isTrue,
    );
    expect(
      shouldTryTokenRefresh(statusCode: 401, path: '/api/users/login'),
      isFalse,
    );
    expect(
      shouldTryTokenRefresh(statusCode: 401, path: '/api/users/refresh'),
      isFalse,
    );
    expect(
      shouldTryTokenRefresh(statusCode: 403, path: '/api/ai/conversations'),
      isFalse,
    );
  });

  group('401 handling', () {
    const storage = FlutterSecureStorage();
    // Khác token cũ (hết hạn sau 1 giờ) để phân biệt request đã làm mới.
    final freshToken = _jwt(
      DateTime.now().toUtc().add(const Duration(hours: 2)),
    );
    late bool loggedOut;

    setUp(() {
      loggedOut = false;
      FlutterSecureStorage.setMockInitialValues({
        // Chưa hết hạn theo đồng hồ máy, nhưng server từ chối (401).
        'auth_token': _jwt(
          DateTime.now().toUtc().add(const Duration(hours: 1)),
        ),
        refreshTokenStorageKey: 'refresh-1',
      });
    });

    Dio buildApi(_FakeAdapter api, SessionRefresher refresher) {
      final dio = buildDio(
        'http://api.test',
        storage,
        refresher: refresher,
        onUnauthorized: () async => loggedOut = true,
      );
      dio.httpClientAdapter = api;
      return dio;
    }

    test('refreshes the JWT and retries the request', () async {
      final refreshAdapter = _FakeAdapter(
        (options) => _json(
          200,
          {'token': freshToken},
          headers: {
            'set-cookie': ['ai_tutor_refresh=refresh-2; Path=/api/users'],
          },
        ),
      );
      final refresher = SessionRefresher(
        storage,
        dio: Dio(BaseOptions(baseUrl: 'http://api.test'))
          ..httpClientAdapter = refreshAdapter,
      );
      final api = _FakeAdapter(
        (options) => options.headers['Authorization'] == 'Bearer $freshToken'
            ? _json(200, {'ok': true})
            : _json(401, {'error': 'expired'}),
      );

      final response = await buildApi(api, refresher).get<dynamic>('/api/x');

      expect(response.statusCode, 200);
      expect(api.requests, hasLength(2));
      expect(
        refreshAdapter.requests.single.headers['Cookie'],
        'ai_tutor_refresh=refresh-1',
      );
      expect(await storage.read(key: 'auth_token'), freshToken);
      expect(await storage.read(key: refreshTokenStorageKey), 'refresh-2');
      expect(loggedOut, isFalse);
    });

    test('logs out when the refresh token is rejected', () async {
      final refresher = SessionRefresher(
        storage,
        dio: Dio(BaseOptions(baseUrl: 'http://api.test'))
          ..httpClientAdapter = _FakeAdapter(
            (_) => _json(401, {'error': 'invalid'}),
          ),
      );
      final api = _FakeAdapter((_) => _json(401, {'error': 'expired'}));

      await expectLater(
        buildApi(api, refresher).get<dynamic>('/api/x'),
        throwsA(isA<DioException>()),
      );
      expect(loggedOut, isTrue);
    });

    test(
      'keeps the session when refresh fails because of the network',
      () async {
        final refresher = SessionRefresher(
          storage,
          dio: Dio(BaseOptions(baseUrl: 'http://api.test'))
            ..httpClientAdapter = _FakeAdapter(
              (_) => throw DioException.connectionError(
                requestOptions: RequestOptions(path: refreshPath),
                reason: 'offline',
              ),
            ),
        );
        final api = _FakeAdapter((_) => _json(401, {'error': 'expired'}));

        await expectLater(
          buildApi(api, refresher).get<dynamic>('/api/x'),
          throwsA(isA<DioException>()),
        );
        expect(loggedOut, isFalse);
      },
    );

    test('concurrent 401s share a single refresh call', () async {
      final refreshAdapter = _FakeAdapter(
        (_) => _json(200, {'token': freshToken}),
      );
      final refresher = SessionRefresher(
        storage,
        dio: Dio(BaseOptions(baseUrl: 'http://api.test'))
          ..httpClientAdapter = refreshAdapter,
      );
      final api = _FakeAdapter(
        (options) => options.headers['Authorization'] == 'Bearer $freshToken'
            ? _json(200, {'ok': true})
            : _json(401, {'error': 'expired'}),
      );
      final dio = buildApi(api, refresher);

      final results = await Future.wait([
        dio.get<dynamic>('/api/a'),
        dio.get<dynamic>('/api/b'),
        dio.get<dynamic>('/api/c'),
      ]);

      expect(results.map((r) => r.statusCode), everyElement(200));
      expect(refreshAdapter.requests, hasLength(1));
    });
  });
}
