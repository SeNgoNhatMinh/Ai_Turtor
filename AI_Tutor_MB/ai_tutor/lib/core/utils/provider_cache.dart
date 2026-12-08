import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';

/// Thời gian giữ dữ liệu của các tab sau khi tải xong.
const tabDataCacheDuration = Duration(minutes: 5);

extension ProviderCacheRef<T> on Ref<T> {
  /// Chạy [load] và giữ kết quả thêm [duration], kể cả khi không còn màn hình
  /// nào dùng — quay lại tab sẽ hiện ngay thay vì tải lại và hiện skeleton.
  /// Lỗi không được giữ: lần sau vào tab sẽ tải lại. Hết hạn mà không còn ai
  /// dùng thì provider tự hủy như autoDispose thường.
  Future<R> cachedFor<R>(
    Future<R> Function() load, {
    Duration duration = tabDataCacheDuration,
  }) async {
    final link = keepAlive();
    final timer = Timer(duration, link.close);
    onDispose(timer.cancel);
    try {
      return await load();
    } catch (_) {
      timer.cancel();
      link.close();
      rethrow;
    }
  }
}
