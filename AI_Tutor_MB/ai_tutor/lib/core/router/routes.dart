abstract final class AppRoutes {
  static const splash = '/splash';
  static const login = '/login';
  static const register = '/register';

  static const studentHome = '/s/home';
  static const studentCourses = '/s/courses';
  static const studentTutor = '/s/tutor';
  static const studentCodeMentor = '/s/tutor/code-mentor';
  static const studentMaterials = '/s/materials';
  static const studentProgress = '/s/progress';
  static const studentProfile = '/s/profile';
  static const escalationHistory = '/s/profile/escalations';

  static String studentSupport({String? ticketId}) {
    final uri = Uri(
      path: escalationHistory,
      queryParameters: ticketId != null && ticketId.isNotEmpty
          ? {'ticket': ticketId}
          : null,
    );
    return uri.toString();
  }

  static String studentTutorChat(String conversationId, {String? messageId}) {
    final uri = Uri(
      path: '/s/tutor/$conversationId',
      queryParameters: messageId != null && messageId.isNotEmpty
          ? {'messageId': messageId}
          : null,
    );
    return uri.toString();
  }

  static String studentImprovePlan(String courseId) =>
      '/s/profile/improve/$courseId';
  static String escalationOffer(String escalationId) =>
      '/s/escalation/$escalationId/offer';
  static String liveChat(
    String chatRoomId, {
    String? mentorId,
    bool? mentorOnline,
  }) {
    return Uri(
      path: '/chat/$chatRoomId',
      queryParameters: {
        if (mentorId != null && mentorId.isNotEmpty) 'mentorId': mentorId,
        if (mentorOnline != null) 'mentorOnline': mentorOnline.toString(),
      },
    ).toString();
  }


  static const studentQuiz = '/s/quiz';
  static String studentQuizForCourse(String courseId) => '/s/quiz/$courseId';

  // ── Admin shell routes ──────────────────────────────────────────


  static const notifications = '/notifications';
  static const editProfile = '/profile/edit';
  static const changePassword = '/profile/change-password';

  /// Thứ tự phải khớp các mục của thanh tab sinh viên (StudentShell).
  static const studentShellRoutes = [
    studentHome,
    studentQuiz,
    studentTutor,
    studentProgress,
    studentProfile,
  ];
}
