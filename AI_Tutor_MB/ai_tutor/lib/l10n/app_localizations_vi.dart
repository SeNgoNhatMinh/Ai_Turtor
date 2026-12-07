// ignore: unused_import
import 'package:intl/intl.dart' as intl;
import 'app_localizations.dart';

// ignore_for_file: type=lint

/// The translations for Vietnamese (`vi`).
class AppLocalizationsVi extends AppLocalizations {
  AppLocalizationsVi([String locale = 'vi']) : super(locale);

  @override
  String get tabHome => 'Trang chủ';

  @override
  String get tabProfile => 'Hồ sơ';

  @override
  String get loginTitle => 'Đăng nhập';

  @override
  String get registerTitle => 'Tạo tài khoản';

  @override
  String get registerTagline => 'Gia nhập cộng đồng học tập FPT';

  @override
  String get studentEmailLabel => 'Email sinh viên';

  @override
  String get googleSignInComingSoon => 'Đăng nhập Google sẽ sớm có mặt.';

  @override
  String get forgotPasswordComingSoon =>
      'Tính năng quên mật khẩu đang được phát triển.';

  @override
  String get termsAgreementPrefix => 'Tôi đồng ý với ';

  @override
  String get termsLink => 'Điều khoản';

  @override
  String get termsAgreementMiddle => ' & ';

  @override
  String get privacyLink => 'Chính sách bảo mật';

  @override
  String get termsAgreementSuffix => ' của FPT.';

  @override
  String get termsRequired => 'Vui lòng đồng ý với điều khoản để tiếp tục.';

  @override
  String passwordStrengthLabel(String level) {
    return 'Độ mạnh: $level';
  }

  @override
  String get passwordStrengthWeak => 'Yếu';

  @override
  String get passwordStrengthFair => 'Khá';

  @override
  String get passwordStrengthGood => 'Tốt';

  @override
  String get passwordStrengthStrong => 'Mạnh';

  @override
  String get retry => 'Thử lại';

  @override
  String get offlineMessage => 'Mất kết nối mạng';

  @override
  String get emailHint => 'se18xxxx@fpt.edu.vn';

  @override
  String get passwordLabel => 'Mật khẩu';

  @override
  String get fullNameLabel => 'Họ và tên';

  @override
  String get phoneLabel => 'Số điện thoại';

  @override
  String get registerButton => 'Tạo tài khoản';

  @override
  String get hasAccount => 'Đã có tài khoản?';

  @override
  String greeting(String name) {
    return 'Chào, $name 👋';
  }

  @override
  String get tabAskCoc => 'Hỏi AI Tutor';

  @override
  String get aiLanguageHintTitle => 'Ngôn ngữ hỗ trợ';

  @override
  String get aiLanguageHintBody =>
      'Hệ thống chỉ hỗ trợ tiếng Việt và tiếng Anh.\n\nĐể độ chính xác cao nhất (đặc biệt thuật ngữ học thuật và kỹ thuật), hãy dùng từ khóa tiếng Anh trong câu hỏi khi có thể.';

  @override
  String get aiLanguageHintGotIt => 'Đã hiểu';

  @override
  String get chatToday => 'Hôm nay';

  @override
  String get reviewHelpfulPrompt => 'Đánh giá';

  @override
  String get pinnedLabel => 'Đã ghim';

  @override
  String get pinnedMessagesTitle => 'Tin đã ghim';

  @override
  String get messagePinnedSnack => 'Đã ghim tin nhắn';

  @override
  String get messageUnpinnedSnack => 'Đã bỏ ghim tin nhắn';

  @override
  String get viewPinnedMessages => 'Xem tin đã ghim';

  @override
  String get unpinMessage => 'Bỏ ghim';

  @override
  String get copiedSnack => 'Đã sao chép';

  @override
  String get viewImprovePlan => 'Xem kế hoạch cải thiện';

  @override
  String get emptyCoursesTitle => 'Bạn chưa có môn học nào';

  @override
  String get emptyCoursesMessage =>
      'Liên hệ giảng viên để được thêm vào lớp học.';

  @override
  String get refresh => 'Làm mới';

  @override
  String get askAboutCourse => 'Hỏi AI Tutor về môn này';

  @override
  String get newConversation => 'Cuộc trò chuyện mới';

  @override
  String get emptyConversationsTitle => 'Chưa có cuộc trò chuyện';

  @override
  String get emptyConversationsMessage =>
      'Bắt đầu hỏi AI Tutor về bài học của bạn.';

  @override
  String get selectCourse => 'Chọn môn học';

  @override
  String get sendMessage => 'Gửi';

  @override
  String get stopGenerating => 'Dừng';

  @override
  String get codeMentor => 'Code Mentor';

  @override
  String get codeMentorDisclaimer =>
      'Code Mentor hướng dẫn, không làm hộ bài tập.';

  @override
  String get assignmentRelated => 'Liên quan bài tập?';

  @override
  String get askCodeMentor => 'Hỏi Code Mentor';

  @override
  String get codeLabel => 'Mã nguồn';

  @override
  String get questionLabel => 'Câu hỏi';

  @override
  String get logout => 'Đăng xuất';

  @override
  String get safetyBadge => 'Đã giới hạn để bảo vệ mục tiêu học tập';

  @override
  String get reviewSubmittedSnack =>
      'Cảm ơn phản hồi! AI Tutor chưa cập nhật ngay từ đánh giá này.';

  @override
  String get reviewSubmittedSnackMentor =>
      'Đã gửi phản hồi — mentor sẽ kiểm tra. AI Tutor chưa học từ review này.';

  @override
  String get reviewSubmittedSnackSenior =>
      'Đã gửi báo lỗi — Senior sẽ xem xét. AI Tutor chưa học từ review này.';

  @override
  String get reviewWrongDialogTitle => 'Báo câu trả lời sai';

  @override
  String get reviewReportDialogTitle => 'Báo lỗi nguồn hoặc tài liệu';

  @override
  String get reviewFeedbackHint => 'Mô tả vấn đề (mentor/senior sẽ kiểm tra)';

  @override
  String get reviewCorrectionHint => 'Gợi ý câu trả lời đúng (tuỳ chọn)';

  @override
  String get reviewFeedbackRequired => 'Vui lòng mô tả vấn đề';

  @override
  String get reviewSubmitFeedback => 'Gửi phản hồi';

  @override
  String get reviewAlreadySubmitted => 'Đã gửi phản hồi';

  @override
  String get generatePlan => 'Tạo gợi ý mới';

  @override
  String get completePlan => 'Đánh dấu hoàn thành';

  @override
  String get emptyPlanTitle => 'Chưa có kế hoạch cải thiện';

  @override
  String get deleteConversation => 'Xóa';

  @override
  String get escalationOfferTitle => 'Đề xuất người hỗ trợ';

  @override
  String get escalationOfferHeading => 'Chọn người hỗ trợ';

  @override
  String get escalationClassTeacherHint =>
      'Giảng viên lớp của bạn sẽ hỗ trợ bạn xác minh câu trả lời.';

  @override
  String get escalationMatchingHint =>
      'Chúng tôi gợi ý mentor phù hợp nhất với câu hỏi của bạn.';

  @override
  String get originalQuestion => 'Câu hỏi gốc';

  @override
  String get suggestedMentors => 'Người hỗ trợ đề xuất';

  @override
  String get noMentorsTitle => 'Chưa có mentor khả dụng';

  @override
  String get noMentorsMessage => 'Thử lại sau hoặc huỷ yêu cầu hỗ trợ.';

  @override
  String get cancelEscalation => 'Huỷ yêu cầu';

  @override
  String get liveChatTitle => 'Trò chuyện trực tiếp';

  @override
  String get liveChatInputHint => 'Nhắn cho mentor...';

  @override
  String get liveChatEmptyTitle => 'Bắt đầu trò chuyện';

  @override
  String get liveChatEmptyMessage =>
      'Gửi tin nhắn để trao đổi với giảng viên/mentor về câu hỏi của bạn.';

  @override
  String get liveChatAiPreviewLabel => 'Phản hồi AI (tham khảo)';

  @override
  String get chatRoomClosed => 'Phòng chat đã đóng — chỉ xem lại tin nhắn.';

  @override
  String get escalationContext => 'Ngữ cảnh câu hỏi';

  @override
  String get closeChatTitle => 'Kết thúc trò chuyện';

  @override
  String get rateMentor => 'Đánh giá mentor';

  @override
  String get feedbackLabel => 'Phản hồi (tuỳ chọn)';

  @override
  String get closeChatConfirm => 'Đóng phòng chat';

  @override
  String get escalationHistoryTitle => 'Lịch sử hỗ trợ';

  @override
  String get emptyEscalationHistoryTitle => 'Chưa có lịch sử hỗ trợ';

  @override
  String get emptyEscalationHistoryMessage =>
      'Các yêu cầu escalate sẽ hiện ở đây.';

  @override
  String get notificationsTitle => 'Thông báo';

  @override
  String get emptyNotificationsTitle => 'Không có thông báo';

  @override
  String get emptyNotificationsMessage => 'Mọi thứ đã được cập nhật.';

  @override
  String get editProfileTitle => 'Chỉnh sửa hồ sơ';

  @override
  String get fullNameRequired => 'Vui lòng nhập họ và tên';

  @override
  String get profileUpdated => 'Đã cập nhật hồ sơ';

  @override
  String get saveChanges => 'Lưu thay đổi';

  @override
  String get bioLabel => 'Giới thiệu';

  @override
  String get addressLabel => 'Địa chỉ';

  @override
  String get cityLabel => 'Thành phố';

  @override
  String get improvePlanTitle => 'Kế hoạch cải thiện';

  @override
  String improvePlanSubtitle(String courseCode) {
    return '$courseCode · AI Tutor gợi ý cho bạn';
  }

  @override
  String get improvePlanDefaultSummary =>
      'Bạn yếu ở một số chủ đề. Hoàn thành kế hoạch để nâng điểm cuối kỳ.';

  @override
  String get improveTopicsHeading => 'CHỦ ĐỀ CẦN CỦNG CỐ';

  @override
  String get improveRoadmapHeading => 'LỘ TRÌNH 3 BƯỚC';

  @override
  String get learnNow => 'Học ngay';

  @override
  String get pinSuggestion => 'Ghim gợi ý';

  @override
  String get unpinSuggestion => 'Bỏ ghim';

  @override
  String riskLevelLabel(String level) {
    return 'MỨC RỦI RO: $level';
  }

  @override
  String get riskLevelHigh => 'CAO';

  @override
  String get riskLevelMedium => 'TRUNG BÌNH';

  @override
  String get riskLevelLow => 'THẤP';

  @override
  String get planStepCompleted => 'Hoàn thành';

  @override
  String get planStepInProgress => 'Đang làm';

  @override
  String get planStepNotStarted => 'Chưa bắt đầu';

  @override
  String get profileHelpFeedback => 'Trợ giúp & Phản hồi';

  @override
  String get profileHelpComingSoon =>
      'Tính năng trợ giúp đang được phát triển.';

  @override
  String get changePasswordTitle => 'Đổi mật khẩu';

  @override
  String get changePasswordCurrentLabel => 'Mật khẩu hiện tại';

  @override
  String get changePasswordNewLabel => 'Mật khẩu mới';

  @override
  String get changePasswordConfirmLabel => 'Xác nhận mật khẩu mới';

  @override
  String get changePasswordSaveBtn => 'Cập nhật mật khẩu';

  @override
  String get changePasswordSuccess => 'Đổi mật khẩu thành công.';

  @override
  String get changePasswordMismatch => 'Mật khẩu mới không khớp.';

  @override
  String get changePasswordTooShort => 'Mật khẩu phải có ít nhất 6 ký tự.';
}
