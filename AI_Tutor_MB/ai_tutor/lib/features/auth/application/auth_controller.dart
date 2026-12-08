import 'dart:async';

import 'package:flutter/widgets.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/network/network_providers.dart';
import '../../../core/network/session_refresher.dart';
import '../../../core/utils/status_style.dart';
import '../../../shared/models/auth_session.dart';
import '../data/auth_repository.dart';

/// Làm mới JWT khi còn ít hơn khoảng này (app quay lại sau khi khóa máy).
const _refreshAhead = Duration(minutes: 2);

class AuthController extends AsyncNotifier<AuthSession?> {
  @override
  Future<AuthSession?> build() async {
    final lifecycle = AppLifecycleListener(onResume: _onResume);
    ref.onDispose(lifecycle.dispose);

    final repository = ref.read(authRepositoryProvider);
    final stored = await _readStoredSessionWithRetry(repository);
    if (stored == null) return null;
    var session = stored;
    // Phiên cũ của giảng viên/mentor không được dùng trên mobile.
    if (!isMobileAllowedRole(session.role)) {
      await repository.logout();
      return null;
    }
    try {
      await repository.migrateKeychainAccessibility();
    } catch (_) {
      // Chỉ là tối ưu cho lần mở máy sau; không chặn đăng nhập.
    }

    // Mở lại app sau nhiều giờ: JWT (15–20 phút) đã hết hạn → đổi refresh
    // token lấy JWT mới thay vì bắt đăng nhập lại.
    if (_expiresSoon(session.token)) {
      try {
        final token = await ref.read(sessionRefresherProvider).refresh();
        session = session.copyWith(token: token);
      } on RefreshRejectedException {
        if (_isExpired(session.token)) {
          await repository.logout();
          return null;
        }
      } catch (_) {
        // Mất mạng: giữ phiên; request sau sẽ tự làm mới lại.
      }
    }
    return session;
  }

  /// Sau khi bật lại máy, Keychain có thể chưa đọc được trong giây đầu →
  /// thử lại vài lần thay vì coi như đã đăng xuất.
  Future<AuthSession?> _readStoredSessionWithRetry(
    AuthRepository repository,
  ) async {
    for (var attempt = 0; ; attempt++) {
      try {
        return await repository.readStoredSession();
      } catch (_) {
        if (attempt >= 2) rethrow;
        await Future<void>.delayed(Duration(milliseconds: 400 * (attempt + 1)));
      }
    }
  }

  Future<void> _onResume() async {
    // Lần đọc trước lỗi (Keychain bị khóa) → đọc lại khi người dùng mở app.
    if (state.hasError) {
      ref.invalidateSelf();
      return;
    }
    final session = state.valueOrNull;
    if (session == null || !_expiresSoon(session.token)) return;
    try {
      await ref.read(sessionRefresherProvider).refresh();
    } on RefreshRejectedException {
      if (_isExpired(state.valueOrNull?.token)) await logout();
    } catch (_) {
      // Mất mạng: thử lại ở request tiếp theo.
    }
  }

  static bool _expiresSoon(String? token) {
    final expiry = jwtExpiry(token);
    return expiry != null &&
        expiry.isBefore(DateTime.now().toUtc().add(_refreshAhead));
  }

  static bool _isExpired(String? token) {
    final expiry = jwtExpiry(token);
    return expiry != null && expiry.isBefore(DateTime.now().toUtc());
  }

  /// Gọi bởi [SessionRefresher] khi có JWT mới (websocket, payload n8n…).
  void applyRefreshedToken(String token) {
    final current = state.valueOrNull;
    if (current == null || current.token == token) return;
    state = AsyncData(current.copyWith(token: token));
  }

  Future<void> login(String email, String password) async {
    state = const AsyncLoading();
    state = await AsyncValue.guard(() async {
      final repository = ref.read(authRepositoryProvider);
      final session = await repository.login(email, password);
      if (!isMobileAllowedRole(session.role)) {
        await repository.logout();
        throw StateError(mobileRoleNotAllowedMessage);
      }
      return session;
    });
  }

  Future<void> register({
    required String email,
    required String password,
    required String fullName,
    String? phone,
  }) async {
    state = const AsyncLoading();
    state = await AsyncValue.guard(
      () => ref
          .read(authRepositoryProvider)
          .register(
            email: email,
            password: password,
            fullName: fullName,
            phone: phone,
          ),
    );
  }

  /// Đồng bộ tên/avatar vào session hiện tại sau khi người dùng sửa hồ sơ.
  Future<void> applyProfileUpdate({
    required String fullName,
    String? avatarUrl,
  }) async {
    final current = state.valueOrNull;
    if (current == null) return;
    await ref
        .read(authRepositoryProvider)
        .updateStoredProfile(fullName: fullName, avatarUrl: avatarUrl);
    state = AsyncData(
      current.copyWith(fullName: fullName, avatarUrl: avatarUrl),
    );
  }

  Future<void> logout() async {
    await ref.read(authRepositoryProvider).logout();
    state = const AsyncData(null);
  }
}

final authControllerProvider =
    AsyncNotifierProvider<AuthController, AuthSession?>(AuthController.new);

typedef SessionIdentity = ({String userId, String role});

/// userId + role của phiên hiện tại. KHÔNG đổi khi chỉ JWT được làm mới, nên
/// provider dữ liệu theo dõi nó sẽ không tải lại mỗi lần đổi token.
final sessionIdentityProvider = Provider<SessionIdentity?>((ref) {
  return ref.watch(
    authControllerProvider.select((auth) {
      final session = auth.valueOrNull;
      return session == null
          ? null
          : (userId: session.userId, role: session.role);
    }),
  );
});

final currentUserIdProvider = Provider<String>((ref) {
  final session = ref.watch(authControllerProvider).valueOrNull;
  if (session == null) {
    throw StateError('User not authenticated');
  }
  return session.userId;
});

final currentUserRoleProvider = Provider<String>((ref) {
  return ref.watch(authControllerProvider).valueOrNull?.role ?? 'STUDENT';
});

final currentAuthTokenProvider = Provider<String?>((ref) {
  return ref.watch(authControllerProvider).valueOrNull?.token;
});
