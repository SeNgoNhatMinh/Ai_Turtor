import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_localizations/flutter_localizations.dart';
import 'package:intl/intl.dart' as intl;

import 'app_localizations_vi.dart';

// ignore_for_file: type=lint

/// Callers can lookup localized strings with an instance of AppLocalizations
/// returned by `AppLocalizations.of(context)`.
///
/// Applications need to include `AppLocalizations.delegate()` in their app's
/// `localizationDelegates` list, and the locales they support in the app's
/// `supportedLocales` list. For example:
///
/// ```dart
/// import 'l10n/app_localizations.dart';
///
/// return MaterialApp(
///   localizationsDelegates: AppLocalizations.localizationsDelegates,
///   supportedLocales: AppLocalizations.supportedLocales,
///   home: MyApplicationHome(),
/// );
/// ```
///
/// ## Update pubspec.yaml
///
/// Please make sure to update your pubspec.yaml to include the following
/// packages:
///
/// ```yaml
/// dependencies:
///   # Internationalization support.
///   flutter_localizations:
///     sdk: flutter
///   intl: any # Use the pinned version from flutter_localizations
///
///   # Rest of dependencies
/// ```
///
/// ## iOS Applications
///
/// iOS applications define key application metadata, including supported
/// locales, in an Info.plist file that is built into the application bundle.
/// To configure the locales supported by your app, you’ll need to edit this
/// file.
///
/// First, open your project’s ios/Runner.xcworkspace Xcode workspace file.
/// Then, in the Project Navigator, open the Info.plist file under the Runner
/// project’s Runner folder.
///
/// Next, select the Information Property List item, select Add Item from the
/// Editor menu, then select Localizations from the pop-up menu.
///
/// Select and expand the newly-created Localizations item then, for each
/// locale your application supports, add a new item and select the locale
/// you wish to add from the pop-up menu in the Value field. This list should
/// be consistent with the languages listed in the AppLocalizations.supportedLocales
/// property.
abstract class AppLocalizations {
  AppLocalizations(String locale)
    : localeName = intl.Intl.canonicalizedLocale(locale.toString());

  final String localeName;

  static AppLocalizations? of(BuildContext context) {
    return Localizations.of<AppLocalizations>(context, AppLocalizations);
  }

  static const LocalizationsDelegate<AppLocalizations> delegate =
      _AppLocalizationsDelegate();

  /// A list of this localizations delegate along with the default localizations
  /// delegates.
  ///
  /// Returns a list of localizations delegates containing this delegate along with
  /// GlobalMaterialLocalizations.delegate, GlobalCupertinoLocalizations.delegate,
  /// and GlobalWidgetsLocalizations.delegate.
  ///
  /// Additional delegates can be added by appending to this list in
  /// MaterialApp. This list does not have to be used at all if a custom list
  /// of delegates is preferred or required.
  static const List<LocalizationsDelegate<dynamic>> localizationsDelegates =
      <LocalizationsDelegate<dynamic>>[
        delegate,
        GlobalMaterialLocalizations.delegate,
        GlobalCupertinoLocalizations.delegate,
        GlobalWidgetsLocalizations.delegate,
      ];

  /// A list of this localizations delegate's supported locales.
  static const List<Locale> supportedLocales = <Locale>[Locale('vi')];

  /// No description provided for @tabHome.
  ///
  /// In vi, this message translates to:
  /// **'Trang chủ'**
  String get tabHome;

  /// No description provided for @tabProfile.
  ///
  /// In vi, this message translates to:
  /// **'Hồ sơ'**
  String get tabProfile;

  /// No description provided for @loginTitle.
  ///
  /// In vi, this message translates to:
  /// **'Đăng nhập'**
  String get loginTitle;

  /// No description provided for @registerTitle.
  ///
  /// In vi, this message translates to:
  /// **'Tạo tài khoản'**
  String get registerTitle;

  /// No description provided for @registerTagline.
  ///
  /// In vi, this message translates to:
  /// **'Gia nhập cộng đồng học tập FPT'**
  String get registerTagline;

  /// No description provided for @studentEmailLabel.
  ///
  /// In vi, this message translates to:
  /// **'Email sinh viên'**
  String get studentEmailLabel;

  /// No description provided for @googleSignInComingSoon.
  ///
  /// In vi, this message translates to:
  /// **'Đăng nhập Google sẽ sớm có mặt.'**
  String get googleSignInComingSoon;

  /// No description provided for @forgotPasswordComingSoon.
  ///
  /// In vi, this message translates to:
  /// **'Tính năng quên mật khẩu đang được phát triển.'**
  String get forgotPasswordComingSoon;

  /// No description provided for @termsAgreementPrefix.
  ///
  /// In vi, this message translates to:
  /// **'Tôi đồng ý với '**
  String get termsAgreementPrefix;

  /// No description provided for @termsLink.
  ///
  /// In vi, this message translates to:
  /// **'Điều khoản'**
  String get termsLink;

  /// No description provided for @termsAgreementMiddle.
  ///
  /// In vi, this message translates to:
  /// **' & '**
  String get termsAgreementMiddle;

  /// No description provided for @privacyLink.
  ///
  /// In vi, this message translates to:
  /// **'Chính sách bảo mật'**
  String get privacyLink;

  /// No description provided for @termsAgreementSuffix.
  ///
  /// In vi, this message translates to:
  /// **' của FPT.'**
  String get termsAgreementSuffix;

  /// No description provided for @termsRequired.
  ///
  /// In vi, this message translates to:
  /// **'Vui lòng đồng ý với điều khoản để tiếp tục.'**
  String get termsRequired;

  /// No description provided for @passwordStrengthLabel.
  ///
  /// In vi, this message translates to:
  /// **'Độ mạnh: {level}'**
  String passwordStrengthLabel(String level);

  /// No description provided for @passwordStrengthWeak.
  ///
  /// In vi, this message translates to:
  /// **'Yếu'**
  String get passwordStrengthWeak;

  /// No description provided for @passwordStrengthFair.
  ///
  /// In vi, this message translates to:
  /// **'Khá'**
  String get passwordStrengthFair;

  /// No description provided for @passwordStrengthGood.
  ///
  /// In vi, this message translates to:
  /// **'Tốt'**
  String get passwordStrengthGood;

  /// No description provided for @passwordStrengthStrong.
  ///
  /// In vi, this message translates to:
  /// **'Mạnh'**
  String get passwordStrengthStrong;

  /// No description provided for @retry.
  ///
  /// In vi, this message translates to:
  /// **'Thử lại'**
  String get retry;

  /// No description provided for @offlineMessage.
  ///
  /// In vi, this message translates to:
  /// **'Mất kết nối mạng'**
  String get offlineMessage;

  /// No description provided for @emailHint.
  ///
  /// In vi, this message translates to:
  /// **'se18xxxx@fpt.edu.vn'**
  String get emailHint;

  /// No description provided for @passwordLabel.
  ///
  /// In vi, this message translates to:
  /// **'Mật khẩu'**
  String get passwordLabel;

  /// No description provided for @fullNameLabel.
  ///
  /// In vi, this message translates to:
  /// **'Họ và tên'**
  String get fullNameLabel;

  /// No description provided for @phoneLabel.
  ///
  /// In vi, this message translates to:
  /// **'Số điện thoại'**
  String get phoneLabel;

  /// No description provided for @registerButton.
  ///
  /// In vi, this message translates to:
  /// **'Tạo tài khoản'**
  String get registerButton;

  /// No description provided for @hasAccount.
  ///
  /// In vi, this message translates to:
  /// **'Đã có tài khoản?'**
  String get hasAccount;

  /// No description provided for @greeting.
  ///
  /// In vi, this message translates to:
  /// **'Chào, {name} 👋'**
  String greeting(String name);

  /// No description provided for @tabAskCoc.
  ///
  /// In vi, this message translates to:
  /// **'Hỏi AI Tutor'**
  String get tabAskCoc;

  /// No description provided for @aiLanguageHintTitle.
  ///
  /// In vi, this message translates to:
  /// **'Ngôn ngữ hỗ trợ'**
  String get aiLanguageHintTitle;

  /// No description provided for @aiLanguageHintBody.
  ///
  /// In vi, this message translates to:
  /// **'Hệ thống chỉ hỗ trợ tiếng Việt và tiếng Anh.\n\nĐể độ chính xác cao nhất (đặc biệt thuật ngữ học thuật và kỹ thuật), hãy dùng từ khóa tiếng Anh trong câu hỏi khi có thể.'**
  String get aiLanguageHintBody;

  /// No description provided for @aiLanguageHintGotIt.
  ///
  /// In vi, this message translates to:
  /// **'Đã hiểu'**
  String get aiLanguageHintGotIt;

  /// No description provided for @chatToday.
  ///
  /// In vi, this message translates to:
  /// **'Hôm nay'**
  String get chatToday;

  /// No description provided for @reviewHelpfulPrompt.
  ///
  /// In vi, this message translates to:
  /// **'Đánh giá'**
  String get reviewHelpfulPrompt;

  /// No description provided for @pinnedLabel.
  ///
  /// In vi, this message translates to:
  /// **'Đã ghim'**
  String get pinnedLabel;

  /// No description provided for @pinnedMessagesTitle.
  ///
  /// In vi, this message translates to:
  /// **'Tin đã ghim'**
  String get pinnedMessagesTitle;

  /// No description provided for @messagePinnedSnack.
  ///
  /// In vi, this message translates to:
  /// **'Đã ghim tin nhắn'**
  String get messagePinnedSnack;

  /// No description provided for @messageUnpinnedSnack.
  ///
  /// In vi, this message translates to:
  /// **'Đã bỏ ghim tin nhắn'**
  String get messageUnpinnedSnack;

  /// No description provided for @viewPinnedMessages.
  ///
  /// In vi, this message translates to:
  /// **'Xem tin đã ghim'**
  String get viewPinnedMessages;

  /// No description provided for @unpinMessage.
  ///
  /// In vi, this message translates to:
  /// **'Bỏ ghim'**
  String get unpinMessage;

  /// No description provided for @copiedSnack.
  ///
  /// In vi, this message translates to:
  /// **'Đã sao chép'**
  String get copiedSnack;

  /// No description provided for @viewImprovePlan.
  ///
  /// In vi, this message translates to:
  /// **'Xem kế hoạch cải thiện'**
  String get viewImprovePlan;

  /// No description provided for @emptyCoursesTitle.
  ///
  /// In vi, this message translates to:
  /// **'Bạn chưa có môn học nào'**
  String get emptyCoursesTitle;

  /// No description provided for @emptyCoursesMessage.
  ///
  /// In vi, this message translates to:
  /// **'Liên hệ giảng viên để được thêm vào lớp học.'**
  String get emptyCoursesMessage;

  /// No description provided for @refresh.
  ///
  /// In vi, this message translates to:
  /// **'Làm mới'**
  String get refresh;

  /// No description provided for @askAboutCourse.
  ///
  /// In vi, this message translates to:
  /// **'Hỏi AI Tutor về môn này'**
  String get askAboutCourse;

  /// No description provided for @newConversation.
  ///
  /// In vi, this message translates to:
  /// **'Cuộc trò chuyện mới'**
  String get newConversation;

  /// No description provided for @emptyConversationsTitle.
  ///
  /// In vi, this message translates to:
  /// **'Chưa có cuộc trò chuyện'**
  String get emptyConversationsTitle;

  /// No description provided for @emptyConversationsMessage.
  ///
  /// In vi, this message translates to:
  /// **'Bắt đầu hỏi AI Tutor về bài học của bạn.'**
  String get emptyConversationsMessage;

  /// No description provided for @selectCourse.
  ///
  /// In vi, this message translates to:
  /// **'Chọn môn học'**
  String get selectCourse;

  /// No description provided for @sendMessage.
  ///
  /// In vi, this message translates to:
  /// **'Gửi'**
  String get sendMessage;

  /// No description provided for @stopGenerating.
  ///
  /// In vi, this message translates to:
  /// **'Dừng'**
  String get stopGenerating;

  /// No description provided for @codeMentor.
  ///
  /// In vi, this message translates to:
  /// **'Code Mentor'**
  String get codeMentor;

  /// No description provided for @codeMentorDisclaimer.
  ///
  /// In vi, this message translates to:
  /// **'Code Mentor hướng dẫn, không làm hộ bài tập.'**
  String get codeMentorDisclaimer;

  /// No description provided for @assignmentRelated.
  ///
  /// In vi, this message translates to:
  /// **'Liên quan bài tập?'**
  String get assignmentRelated;

  /// No description provided for @askCodeMentor.
  ///
  /// In vi, this message translates to:
  /// **'Hỏi Code Mentor'**
  String get askCodeMentor;

  /// No description provided for @codeLabel.
  ///
  /// In vi, this message translates to:
  /// **'Mã nguồn'**
  String get codeLabel;

  /// No description provided for @questionLabel.
  ///
  /// In vi, this message translates to:
  /// **'Câu hỏi'**
  String get questionLabel;

  /// No description provided for @logout.
  ///
  /// In vi, this message translates to:
  /// **'Đăng xuất'**
  String get logout;

  /// No description provided for @safetyBadge.
  ///
  /// In vi, this message translates to:
  /// **'Đã giới hạn để bảo vệ mục tiêu học tập'**
  String get safetyBadge;

  /// No description provided for @reviewSubmittedSnack.
  ///
  /// In vi, this message translates to:
  /// **'Cảm ơn phản hồi! AI Tutor chưa cập nhật ngay từ đánh giá này.'**
  String get reviewSubmittedSnack;

  /// No description provided for @reviewSubmittedSnackMentor.
  ///
  /// In vi, this message translates to:
  /// **'Đã gửi phản hồi — mentor sẽ kiểm tra. AI Tutor chưa học từ review này.'**
  String get reviewSubmittedSnackMentor;

  /// No description provided for @reviewSubmittedSnackSenior.
  ///
  /// In vi, this message translates to:
  /// **'Đã gửi báo lỗi — Senior sẽ xem xét. AI Tutor chưa học từ review này.'**
  String get reviewSubmittedSnackSenior;

  /// No description provided for @reviewWrongDialogTitle.
  ///
  /// In vi, this message translates to:
  /// **'Báo câu trả lời sai'**
  String get reviewWrongDialogTitle;

  /// No description provided for @reviewReportDialogTitle.
  ///
  /// In vi, this message translates to:
  /// **'Báo lỗi nguồn hoặc tài liệu'**
  String get reviewReportDialogTitle;

  /// No description provided for @reviewFeedbackHint.
  ///
  /// In vi, this message translates to:
  /// **'Mô tả vấn đề (mentor/senior sẽ kiểm tra)'**
  String get reviewFeedbackHint;

  /// No description provided for @reviewCorrectionHint.
  ///
  /// In vi, this message translates to:
  /// **'Gợi ý câu trả lời đúng (tuỳ chọn)'**
  String get reviewCorrectionHint;

  /// No description provided for @reviewFeedbackRequired.
  ///
  /// In vi, this message translates to:
  /// **'Vui lòng mô tả vấn đề'**
  String get reviewFeedbackRequired;

  /// No description provided for @reviewSubmitFeedback.
  ///
  /// In vi, this message translates to:
  /// **'Gửi phản hồi'**
  String get reviewSubmitFeedback;

  /// No description provided for @reviewAlreadySubmitted.
  ///
  /// In vi, this message translates to:
  /// **'Đã gửi phản hồi'**
  String get reviewAlreadySubmitted;

  /// No description provided for @generatePlan.
  ///
  /// In vi, this message translates to:
  /// **'Tạo gợi ý mới'**
  String get generatePlan;

  /// No description provided for @completePlan.
  ///
  /// In vi, this message translates to:
  /// **'Đánh dấu hoàn thành'**
  String get completePlan;

  /// No description provided for @emptyPlanTitle.
  ///
  /// In vi, this message translates to:
  /// **'Chưa có kế hoạch cải thiện'**
  String get emptyPlanTitle;

  /// No description provided for @deleteConversation.
  ///
  /// In vi, this message translates to:
  /// **'Xóa'**
  String get deleteConversation;

  /// No description provided for @escalationOfferTitle.
  ///
  /// In vi, this message translates to:
  /// **'Đề xuất người hỗ trợ'**
  String get escalationOfferTitle;

  /// No description provided for @escalationOfferHeading.
  ///
  /// In vi, this message translates to:
  /// **'Chọn người hỗ trợ'**
  String get escalationOfferHeading;

  /// No description provided for @escalationClassTeacherHint.
  ///
  /// In vi, this message translates to:
  /// **'Giảng viên lớp của bạn sẽ hỗ trợ bạn xác minh câu trả lời.'**
  String get escalationClassTeacherHint;

  /// No description provided for @escalationMatchingHint.
  ///
  /// In vi, this message translates to:
  /// **'Chúng tôi gợi ý mentor phù hợp nhất với câu hỏi của bạn.'**
  String get escalationMatchingHint;

  /// No description provided for @originalQuestion.
  ///
  /// In vi, this message translates to:
  /// **'Câu hỏi gốc'**
  String get originalQuestion;

  /// No description provided for @suggestedMentors.
  ///
  /// In vi, this message translates to:
  /// **'Người hỗ trợ đề xuất'**
  String get suggestedMentors;

  /// No description provided for @noMentorsTitle.
  ///
  /// In vi, this message translates to:
  /// **'Chưa có mentor khả dụng'**
  String get noMentorsTitle;

  /// No description provided for @noMentorsMessage.
  ///
  /// In vi, this message translates to:
  /// **'Thử lại sau hoặc huỷ yêu cầu hỗ trợ.'**
  String get noMentorsMessage;

  /// No description provided for @cancelEscalation.
  ///
  /// In vi, this message translates to:
  /// **'Huỷ yêu cầu'**
  String get cancelEscalation;

  /// No description provided for @liveChatTitle.
  ///
  /// In vi, this message translates to:
  /// **'Trò chuyện trực tiếp'**
  String get liveChatTitle;

  /// No description provided for @liveChatInputHint.
  ///
  /// In vi, this message translates to:
  /// **'Nhắn cho mentor...'**
  String get liveChatInputHint;

  /// No description provided for @liveChatEmptyTitle.
  ///
  /// In vi, this message translates to:
  /// **'Bắt đầu trò chuyện'**
  String get liveChatEmptyTitle;

  /// No description provided for @liveChatEmptyMessage.
  ///
  /// In vi, this message translates to:
  /// **'Gửi tin nhắn để trao đổi với giảng viên/mentor về câu hỏi của bạn.'**
  String get liveChatEmptyMessage;

  /// No description provided for @liveChatAiPreviewLabel.
  ///
  /// In vi, this message translates to:
  /// **'Phản hồi AI (tham khảo)'**
  String get liveChatAiPreviewLabel;

  /// No description provided for @chatRoomClosed.
  ///
  /// In vi, this message translates to:
  /// **'Phòng chat đã đóng — chỉ xem lại tin nhắn.'**
  String get chatRoomClosed;

  /// No description provided for @escalationContext.
  ///
  /// In vi, this message translates to:
  /// **'Ngữ cảnh câu hỏi'**
  String get escalationContext;

  /// No description provided for @closeChatTitle.
  ///
  /// In vi, this message translates to:
  /// **'Kết thúc trò chuyện'**
  String get closeChatTitle;

  /// No description provided for @rateMentor.
  ///
  /// In vi, this message translates to:
  /// **'Đánh giá mentor'**
  String get rateMentor;

  /// No description provided for @feedbackLabel.
  ///
  /// In vi, this message translates to:
  /// **'Phản hồi (tuỳ chọn)'**
  String get feedbackLabel;

  /// No description provided for @closeChatConfirm.
  ///
  /// In vi, this message translates to:
  /// **'Đóng phòng chat'**
  String get closeChatConfirm;

  /// No description provided for @escalationHistoryTitle.
  ///
  /// In vi, this message translates to:
  /// **'Lịch sử hỗ trợ'**
  String get escalationHistoryTitle;

  /// No description provided for @emptyEscalationHistoryTitle.
  ///
  /// In vi, this message translates to:
  /// **'Chưa có lịch sử hỗ trợ'**
  String get emptyEscalationHistoryTitle;

  /// No description provided for @emptyEscalationHistoryMessage.
  ///
  /// In vi, this message translates to:
  /// **'Các yêu cầu escalate sẽ hiện ở đây.'**
  String get emptyEscalationHistoryMessage;

  /// No description provided for @notificationsTitle.
  ///
  /// In vi, this message translates to:
  /// **'Thông báo'**
  String get notificationsTitle;

  /// No description provided for @emptyNotificationsTitle.
  ///
  /// In vi, this message translates to:
  /// **'Không có thông báo'**
  String get emptyNotificationsTitle;

  /// No description provided for @emptyNotificationsMessage.
  ///
  /// In vi, this message translates to:
  /// **'Mọi thứ đã được cập nhật.'**
  String get emptyNotificationsMessage;

  /// No description provided for @editProfileTitle.
  ///
  /// In vi, this message translates to:
  /// **'Chỉnh sửa hồ sơ'**
  String get editProfileTitle;

  /// No description provided for @fullNameRequired.
  ///
  /// In vi, this message translates to:
  /// **'Vui lòng nhập họ và tên'**
  String get fullNameRequired;

  /// No description provided for @profileUpdated.
  ///
  /// In vi, this message translates to:
  /// **'Đã cập nhật hồ sơ'**
  String get profileUpdated;

  /// No description provided for @saveChanges.
  ///
  /// In vi, this message translates to:
  /// **'Lưu thay đổi'**
  String get saveChanges;

  /// No description provided for @bioLabel.
  ///
  /// In vi, this message translates to:
  /// **'Giới thiệu'**
  String get bioLabel;

  /// No description provided for @addressLabel.
  ///
  /// In vi, this message translates to:
  /// **'Địa chỉ'**
  String get addressLabel;

  /// No description provided for @cityLabel.
  ///
  /// In vi, this message translates to:
  /// **'Thành phố'**
  String get cityLabel;

  /// No description provided for @improvePlanTitle.
  ///
  /// In vi, this message translates to:
  /// **'Kế hoạch cải thiện'**
  String get improvePlanTitle;

  /// No description provided for @improvePlanSubtitle.
  ///
  /// In vi, this message translates to:
  /// **'{courseCode} · AI Tutor gợi ý cho bạn'**
  String improvePlanSubtitle(String courseCode);

  /// No description provided for @improvePlanDefaultSummary.
  ///
  /// In vi, this message translates to:
  /// **'Bạn yếu ở một số chủ đề. Hoàn thành kế hoạch để nâng điểm cuối kỳ.'**
  String get improvePlanDefaultSummary;

  /// No description provided for @improveTopicsHeading.
  ///
  /// In vi, this message translates to:
  /// **'CHỦ ĐỀ CẦN CỦNG CỐ'**
  String get improveTopicsHeading;

  /// No description provided for @improveRoadmapHeading.
  ///
  /// In vi, this message translates to:
  /// **'LỘ TRÌNH 3 BƯỚC'**
  String get improveRoadmapHeading;

  /// No description provided for @learnNow.
  ///
  /// In vi, this message translates to:
  /// **'Học ngay'**
  String get learnNow;

  /// No description provided for @pinSuggestion.
  ///
  /// In vi, this message translates to:
  /// **'Ghim gợi ý'**
  String get pinSuggestion;

  /// No description provided for @unpinSuggestion.
  ///
  /// In vi, this message translates to:
  /// **'Bỏ ghim'**
  String get unpinSuggestion;

  /// No description provided for @riskLevelLabel.
  ///
  /// In vi, this message translates to:
  /// **'MỨC RỦI RO: {level}'**
  String riskLevelLabel(String level);

  /// No description provided for @riskLevelHigh.
  ///
  /// In vi, this message translates to:
  /// **'CAO'**
  String get riskLevelHigh;

  /// No description provided for @riskLevelMedium.
  ///
  /// In vi, this message translates to:
  /// **'TRUNG BÌNH'**
  String get riskLevelMedium;

  /// No description provided for @riskLevelLow.
  ///
  /// In vi, this message translates to:
  /// **'THẤP'**
  String get riskLevelLow;

  /// No description provided for @planStepCompleted.
  ///
  /// In vi, this message translates to:
  /// **'Hoàn thành'**
  String get planStepCompleted;

  /// No description provided for @planStepInProgress.
  ///
  /// In vi, this message translates to:
  /// **'Đang làm'**
  String get planStepInProgress;

  /// No description provided for @planStepNotStarted.
  ///
  /// In vi, this message translates to:
  /// **'Chưa bắt đầu'**
  String get planStepNotStarted;

  /// No description provided for @profileHelpFeedback.
  ///
  /// In vi, this message translates to:
  /// **'Trợ giúp & Phản hồi'**
  String get profileHelpFeedback;

  /// No description provided for @profileHelpComingSoon.
  ///
  /// In vi, this message translates to:
  /// **'Tính năng trợ giúp đang được phát triển.'**
  String get profileHelpComingSoon;

  /// No description provided for @changePasswordTitle.
  ///
  /// In vi, this message translates to:
  /// **'Đổi mật khẩu'**
  String get changePasswordTitle;

  /// No description provided for @changePasswordCurrentLabel.
  ///
  /// In vi, this message translates to:
  /// **'Mật khẩu hiện tại'**
  String get changePasswordCurrentLabel;

  /// No description provided for @changePasswordNewLabel.
  ///
  /// In vi, this message translates to:
  /// **'Mật khẩu mới'**
  String get changePasswordNewLabel;

  /// No description provided for @changePasswordConfirmLabel.
  ///
  /// In vi, this message translates to:
  /// **'Xác nhận mật khẩu mới'**
  String get changePasswordConfirmLabel;

  /// No description provided for @changePasswordSaveBtn.
  ///
  /// In vi, this message translates to:
  /// **'Cập nhật mật khẩu'**
  String get changePasswordSaveBtn;

  /// No description provided for @changePasswordSuccess.
  ///
  /// In vi, this message translates to:
  /// **'Đổi mật khẩu thành công.'**
  String get changePasswordSuccess;

  /// No description provided for @changePasswordMismatch.
  ///
  /// In vi, this message translates to:
  /// **'Mật khẩu mới không khớp.'**
  String get changePasswordMismatch;

  /// No description provided for @changePasswordTooShort.
  ///
  /// In vi, this message translates to:
  /// **'Mật khẩu phải có ít nhất 6 ký tự.'**
  String get changePasswordTooShort;
}

class _AppLocalizationsDelegate
    extends LocalizationsDelegate<AppLocalizations> {
  const _AppLocalizationsDelegate();

  @override
  Future<AppLocalizations> load(Locale locale) {
    return SynchronousFuture<AppLocalizations>(lookupAppLocalizations(locale));
  }

  @override
  bool isSupported(Locale locale) =>
      <String>['vi'].contains(locale.languageCode);

  @override
  bool shouldReload(_AppLocalizationsDelegate old) => false;
}

AppLocalizations lookupAppLocalizations(Locale locale) {
  // Lookup logic when only language code is specified.
  switch (locale.languageCode) {
    case 'vi':
      return AppLocalizationsVi();
  }

  throw FlutterError(
    'AppLocalizations.delegate failed to load unsupported locale "$locale". This is likely '
    'an issue with the localizations generation tool. Please file an issue '
    'on GitHub with a reproducible sample app and the gen-l10n configuration '
    'that was used.',
  );
}
