export const uiCopy = {
  common: {
    refresh: "Làm mới",
    retry: "Thử lại",
    cancel: "Hủy",
    loading: "Đang tải...",
    selectCourse: "Chọn môn học",
  },
  app: {
    brandTitle: "FPT University",
    brandSubtitle: "AI Tutor",
  },
  student: {
    chat: {
      title: "Trò chuyện với AI Tutor",
      subtitle: "Hỏi theo môn học và xem lại lịch sử trao đổi của bạn.",
      empty: "Hãy đặt câu hỏi đầu tiên",
      inputPlaceholder: "Nhập câu hỏi...",
      searchPlaceholder: "Tìm cuộc trò chuyện...",
      sessionLabel: "Phiên học theo môn",
      questionCounter: (count) => `Hôm nay ${count}/10`,
      almostFull: "Còn vài câu hỏi nữa cho môn này hôm nay (10 câu/môn/ngày).",
      full: "Môn này đã hết 10 câu hỏi hôm nay. Cảm ơn bạn đã học cùng mình.",
      sessionCompleteTitle: "Phiên học hôm nay đã hết",
      sessionComplete: "Cảm ơn bạn đã học cùng mình.",
      sessionCompleteHint:
        "Mỗi môn được hỏi 10 câu mỗi ngày. Bạn có thể hỏi môn khác, hoặc quay lại môn này vào ngày mai.",
      switchTitle: "Đổi môn học?",
      switchDescription: "Mỗi môn có lịch sử trò chuyện riêng. Khi đổi môn, hệ thống sẽ mở lịch sử của môn đó.",
      newConversationTitle: "Phiên học hôm nay đã kết thúc",
      rolloverMessage:
        "Môn này đã hết 10 câu hỏi hôm nay. Cảm ơn bạn đã học cùng mình. Bạn có thể hỏi môn khác, hoặc quay lại vào ngày mai.",
      previousConversation: "Quay lại cuộc trò chuyện trước",
      keywordTipTitle: "Mẹo đặt câu hỏi hiệu quả",
      keywordTip:
        "Hãy nhắc đúng tên chủ đề như trong syllabus của môn. Chủ đề càng cụ thể thì AI Tutor càng dễ tìm đúng phần tài liệu để giải thích.",
    },
    codeReview: {
      title: "Kiểm tra mã nguồn",
      subtitle: "Dán mã nguồn hoặc log lỗi để nhận hướng dẫn gỡ lỗi theo ngữ cảnh.",
      empty: "Chưa có kết quả phân tích.",
      inputPlaceholder: "Dán mã nguồn hoặc log lỗi...",
      action: "Phân tích mã nguồn",
    },
    avatar: {
      title: "Trạng thái AI Tutor",
      subtitle: "Robot thể hiện trạng thái của AI Tutor, không phải một chatbot riêng.",
    },
    quizzes: {
      title: "Luyện tập bằng quiz theo tài liệu môn học",
      subtitle: "Tạo quiz tự ôn và xem lại kết quả sau khi nộp.",
      noActive: "Chưa có quiz đang làm. Hãy tạo mới hoặc tiếp tục một quiz.",
      noResult: "Chưa chọn kết quả quiz để xem lại.",
      contextRequired: "Cần chọn môn học đã đăng ký để sử dụng quiz luyện tập.",
      activeReady: "Bạn có một quiz đang làm dở",
      preparing: "Đang tạo quiz từ tài liệu môn học đã lập chỉ mục...",
    },
    materials: {
      title: "Tài liệu học tập",
      subtitle: "Xem và tải tài liệu do giảng viên chia sẻ cho đúng lớp học phần.",
    },
    support: {
      title: "Hỗ trợ từ giảng viên",
      subtitle: "Theo dõi câu hỏi khó, trao đổi với giảng viên phù hợp và nhận câu trả lời chính thức.",
      listTitle: "Yêu cầu hỗ trợ",
      emptyTitle: "Chưa có yêu cầu hỗ trợ",
      emptyDescription:
        "Hãy đặt câu hỏi trong AI Tutor. Câu trả lời thiếu chắc chắn có thể được chuyển tới giảng viên tại đây.",
      detailEmpty: "Chọn một yêu cầu để xem chi tiết",
    },
  },
  teacher: {
    classes: {
      title: "Lớp được phân công",
      subtitle: "Theo dõi sinh viên và ưu tiên các chủ đề cần hỗ trợ trong từng lớp.",
    },
    quizzes: {
      title: "Quiz được giao",
      subtitle: "Tạo draft, kiểm tra đáp án, xuất bản và duyệt điểm quiz trực tuyến.",
    },
    materials: {
      title: "Tài liệu học tập",
      subtitle: "Xem học liệu của lớp được phân công.",
    },
    grading: {
      title: "Chấm quiz",
      subtitle: "Xem bài làm quiz và xác nhận điểm cuối cùng cho sinh viên.",
    },
    review: {
      title: "Hàng chờ hỗ trợ & tri thức AI",
      subtitle: "Xử lý câu hỏi được chuyển lên, phản hồi AI bị báo lỗi và đề xuất tri thức dùng lại.",
    },
    supportKnowledgeTitle: "Hàng chờ hỗ trợ & tri thức AI",
    knowledgeUploadTitle: "Trạng thái cập nhật tri thức AI",
    suggestedAnswerTitle: "Kiểm tra câu trả lời AI được đề xuất",
  },
  admin: {
    dashboard: {
      title: "Tổng quan hệ thống",
      subtitle: "Theo dõi dữ liệu vận hành thật và kiểm tra kết nối các dịch vụ nền tảng.",
    },
    users: {
      title: "Tài khoản & giảng viên",
      subtitle: "Quản lý tài khoản, vai trò, hồ sơ giảng viên và dữ liệu import.",
    },
    mentors: {
      title: "Giảng viên nhận hỗ trợ",
      description: "Hệ thống chỉ giao yêu cầu hỗ trợ cho giảng viên đang bật \"Nhận yêu cầu\". Bấm một giảng viên để xem sinh viên chưa dùng gia sư AI trong từng lớp. Tài khoản và hồ sơ cá nhân nằm ở trang Tài khoản.",
    },
    escalations: {
      title: "Yêu cầu hỗ trợ",
      description: "Câu hỏi sinh viên gửi giảng viên khi cần hỗ trợ thêm ngoài gia sư AI. Bấm một dòng để xem chi tiết.",
    },
    academic: {
      title: "Môn học & lớp học",
      subtitle: "Quản lý môn học, lớp học phần, ghi danh và học liệu dùng chung.",
    },
  },
};
