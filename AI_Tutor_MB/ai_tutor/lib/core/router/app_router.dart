import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../features/ai_tutor/presentation/ai_tutor_screens.dart';
import '../../features/auth/application/auth_controller.dart';
import '../../features/auth/presentation/login_screen.dart';
import '../../features/auth/presentation/splash_screen.dart';
import '../../features/escalation/presentation/escalation_offer_screen.dart';
import '../../features/escalation/presentation/escalation_screens.dart';
import '../../features/home/presentation/student_home_screen.dart';
import '../../features/learning/presentation/learning_progress_screen.dart';
import '../../features/materials/presentation/student_materials_screen.dart';
import '../../features/memory/presentation/improve_plan_screen.dart';
import '../../features/notifications/presentation/notifications_screen.dart';
import '../../features/profile/presentation/change_password_screen.dart';
import '../../features/profile/presentation/edit_profile_screen.dart';
import '../../features/profile/presentation/profile_screen.dart';
import '../../features/quiz/presentation/student_quiz_screens.dart';
import '../theme/app_motion.dart';
import 'routes.dart';
import 'student_shell.dart';

/// Trang gốc của tab: chuyển tab bằng hiệu ứng mờ ngắn thay vì trượt như mở
/// trang mới (iOS mặc định trượt ngang, nhìn như bị "đứng" khi đổi tab).
Page<void> _tabPage(GoRouterState state, Widget child) {
  return CustomTransitionPage<void>(
    key: state.pageKey,
    child: child,
    transitionDuration: Motion.fast,
    reverseTransitionDuration: Motion.fast,
    transitionsBuilder: (_, animation, __, child) => FadeTransition(
      opacity: CurvedAnimation(parent: animation, curve: Curves.easeOut),
      child: child,
    ),
  );
}

class _RouterRefresh extends ChangeNotifier {
  _RouterRefresh(this._ref) {
    _ref.listen(authControllerProvider, (_, __) => notifyListeners());
  }

  final Ref _ref;
}

final _routerRefreshProvider = Provider<_RouterRefresh>((ref) {
  final notifier = _RouterRefresh(ref);
  ref.onDispose(notifier.dispose);
  return notifier;
});

final appRouterProvider = Provider<GoRouter>((ref) {
  final refresh = ref.watch(_routerRefreshProvider);

  return GoRouter(
    initialLocation: AppRoutes.splash,
    refreshListenable: refresh,
    redirect: (context, state) {
      // Đọc state TRONG redirect (không watch ở ngoài) — nếu watch sẽ tạo lại
      // toàn bộ GoRouter mỗi lần auth đổi và reset về initialLocation (splash).
      final auth = ref.read(authControllerProvider);
      final location = state.matchedLocation;
      final isAuthRoute =
          location == AppRoutes.login ||
          location == AppRoutes.register ||
          location == AppRoutes.splash;

      if (location.startsWith('/chat/')) {
        return null;
      }

      if (auth.isLoading && location == AppRoutes.splash) {
        return null;
      }

      final session = auth.valueOrNull;
      if (session == null) {
        return isAuthRoute ? null : AppRoutes.login;
      }

      // Mobile chỉ dành cho sinh viên (AuthController chặn giảng viên,
      // mentor và admin khi đăng nhập).
      if (location == AppRoutes.login ||
          location == AppRoutes.register ||
          location == AppRoutes.splash) {
        return AppRoutes.studentHome;
      }

      return null;
    },
    routes: [
      GoRoute(path: AppRoutes.splash, builder: (_, __) => const SplashScreen()),
      GoRoute(path: AppRoutes.login, builder: (_, __) => const LoginScreen()),
      GoRoute(
        path: AppRoutes.register,
        builder: (_, __) => const RegisterScreen(),
      ),
      GoRoute(
        path: '/chat/:chatRoomId',
        builder: (_, state) => LiveChatScreen(
          chatRoomId: state.pathParameters['chatRoomId']!,
          mentorId: state.uri.queryParameters['mentorId'],
          initialMentorOnline:
              switch (state.uri.queryParameters['mentorOnline']) {
                'true' => true,
                'false' => false,
                _ => null,
              },
        ),
      ),
      GoRoute(
        path: AppRoutes.notifications,
        builder: (_, __) => const NotificationsScreen(),
      ),
      GoRoute(
        path: AppRoutes.editProfile,
        builder: (_, __) => const EditProfileScreen(),
      ),
      GoRoute(
        path: AppRoutes.changePassword,
        builder: (_, __) => const ChangePasswordScreen(),
      ),
      ShellRoute(
        builder: (_, __, child) => StudentShell(child: child),
        routes: [
          GoRoute(
            path: AppRoutes.studentHome,
            pageBuilder: (_, state) =>
                _tabPage(state, const StudentHomeScreen()),
          ),
          GoRoute(
            path: AppRoutes.studentTutor,
            pageBuilder: (_, state) =>
                _tabPage(state, const TutorEntryScreen()),
          ),
          GoRoute(
            path: AppRoutes.studentMaterials,
            builder: (_, __) => const StudentMaterialsScreen(),
          ),
          GoRoute(
            path: AppRoutes.studentProgress,
            pageBuilder: (_, state) =>
                _tabPage(state, const LearningProgressScreen()),
          ),
          GoRoute(
            path: '/s/tutor/code-mentor',
            builder: (_, __) => const CodeMentorScreen(),
          ),
          GoRoute(
            path: '/s/tutor/:conversationId',
            builder: (_, state) => ChatScreen(
              conversationId: state.pathParameters['conversationId']!,
              scrollToMessageId: state.uri.queryParameters['messageId'],
            ),
          ),
          GoRoute(
            path: '/s/escalation/:escalationId/offer',
            builder: (_, state) => EscalationOfferScreen(
              escalationId: state.pathParameters['escalationId']!,
            ),
          ),
          GoRoute(
            path: AppRoutes.studentProfile,
            pageBuilder: (_, state) => _tabPage(state, const ProfileScreen()),
          ),
          GoRoute(
            path: '/s/profile/improve/:courseId',
            builder: (_, state) =>
                ImprovePlanScreen(courseId: state.pathParameters['courseId']!),
          ),
          GoRoute(
            path: AppRoutes.escalationHistory,
            builder: (_, state) => EscalationHistoryScreen(
              ticketId: state.uri.queryParameters['ticket'],
            ),
          ),
          GoRoute(
            path: AppRoutes.studentQuiz,
            pageBuilder: (_, state) =>
                _tabPage(state, const StudentQuizScreen()),
          ),
          GoRoute(
            path: '/s/quiz/:courseId',
            builder: (_, state) => StudentQuizScreen(
              initialCourseId: state.pathParameters['courseId'],
            ),
          ),
        ],
      ),
    ],
  );
});
