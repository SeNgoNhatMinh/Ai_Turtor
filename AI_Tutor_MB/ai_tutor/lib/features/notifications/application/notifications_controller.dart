import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/router/routes.dart';
import '../../../core/network/realtime_providers.dart';
import '../../../shared/models/notification_item.dart';
import '../../auth/application/auth_controller.dart';
import '../../escalation/data/chat_repository.dart';

class NotificationsController
    extends AutoDisposeAsyncNotifier<List<AppNotification>> {
  @override
  Future<List<AppNotification>> build() async {
    ref.watch(realtimeRefreshTickProvider);
    final session = ref.watch(authControllerProvider).valueOrNull;
    if (session == null) return [];

    final items = <AppNotification>[];

    // Mobile chỉ dành cho sinh viên.
    items.addAll(await _studentNotifications(session.userId));

    return items;
  }

  Future<List<AppNotification>> _studentNotifications(String userId) async {
    final items = <AppNotification>[];

    try {
      final unread = await ref
          .read(chatRepositoryProvider)
          .fetchUnread(userId: userId, role: 'STUDENT');
      if (unread.totalUnread > 0) {
        final chatRoomId = unread.rooms.isNotEmpty
            ? unread.rooms.first.chatRoomId
            : null;
        items.add(
          AppNotification(
            id: 'chat-unread',
            title: 'Tin nhắn chưa đọc',
            message:
                'Bạn có ${unread.totalUnread} tin nhắn live chat chưa đọc.',
            type: 'CHAT',
            route: chatRoomId != null
                ? AppRoutes.liveChat(chatRoomId)
                : AppRoutes.escalationHistory,
          ),
        );
      }
    } catch (_) {}

    return items;
  }

}

final notificationsControllerProvider =
    AutoDisposeAsyncNotifierProvider<
      NotificationsController,
      List<AppNotification>
    >(NotificationsController.new);

final notificationCountProvider = Provider<int>((ref) {
  return ref
      .watch(notificationsControllerProvider)
      .maybeWhen(data: (items) => items.length, orElse: () => 0);
});
