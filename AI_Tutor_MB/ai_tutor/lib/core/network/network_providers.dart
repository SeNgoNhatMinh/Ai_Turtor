import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';

import '../../features/auth/application/auth_controller.dart';
import 'dio_client.dart';
import 'session_refresher.dart';

const _secureStorage = FlutterSecureStorage(
  aOptions: AndroidOptions(encryptedSharedPreferences: true),
  // Mặc định iOS là `unlocked`: khi iOS khởi chạy sẵn app lúc máy còn khóa
  // (sau khi bật lại máy) app không đọc được token → bị coi là chưa đăng
  // nhập. `first_unlock` cho đọc sau lần mở khóa đầu tiên kể từ khi bật máy.
  iOptions: IOSOptions(
    accessibility: KeychainAccessibility.first_unlock_this_device,
  ),
);

final secureStorageProvider = Provider<FlutterSecureStorage>(
  (ref) => _secureStorage,
);

Future<void> _handleUnauthorized(Ref ref) async {
  await ref.read(authControllerProvider.notifier).logout();
}

/// Dùng chung cho Spring và n8n để chỉ có một lần làm mới token tại một thời
/// điểm.
final sessionRefresherProvider = Provider<SessionRefresher>((ref) {
  final refresher = SessionRefresher(ref.watch(secureStorageProvider));
  refresher.onTokenRefreshed = (token) =>
      ref.read(authControllerProvider.notifier).applyRefreshedToken(token);
  return refresher;
});

final springDioProvider = Provider<Dio>((ref) {
  return buildSpringDio(
    ref.watch(secureStorageProvider),
    onUnauthorized: () => _handleUnauthorized(ref),
    refresher: ref.watch(sessionRefresherProvider),
  );
});

final n8nDioProvider = Provider<Dio>((ref) {
  return buildN8nDio(
    ref.watch(secureStorageProvider),
    onUnauthorized: () => _handleUnauthorized(ref),
    refresher: ref.watch(sessionRefresherProvider),
  );
});
