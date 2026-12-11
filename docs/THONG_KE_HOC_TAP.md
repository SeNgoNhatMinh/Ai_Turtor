# Thống kê học tập cho Admin (nhánh long/features)

Ngày: 12/12/2026. Code lấy từ main mới nhất (ef12181a), làm trên nhánh `long/features`, không merge vào main.

## 1. Đã làm gì

Chỉ **Admin** có trang thống kê: menu Hệ thống > **Thống kê học tập** (`/admin/learning-statistics`). Sinh viên, giảng viên, Senior **không** có trang này và không gọi được các API thống kê (trả 403).

Trang chỉ **đọc** dữ liệu, không sửa, không xóa gì. Có 5 tab:

| Tab | Xem được gì |
|---|---|
| Tổng quan | Số môn, số lớp, số tài khoản sinh viên / giảng viên / Senior; tổng câu hỏi, câu trả lời đúng / sai, tỉ lệ đúng, lượt học, số SV theo mức |
| Theo môn | Mỗi môn: bao nhiêu SV hỏi, số câu hỏi, đúng / sai, tỉ lệ đúng, lượt học, số SV theo mức. Bấm nút con mắt để xem **từng sinh viên** của môn: ai hỏi, trả lời đúng hay sai, tỉ lệ đúng, mức hiện tại |
| Sinh viên | Mỗi sinh viên: số môn, câu hỏi, đúng / sai, tỉ lệ đúng, lượt học, mức. Bấm để xem theo từng môn |
| Giảng viên | Mỗi giảng viên: lớp phụ trách, sinh viên của các lớp đó đã hỏi bao nhiêu, tỉ lệ đúng, số SV theo mức, số câu được chuyển lên (đã xử lý / đang mở) |
| Senior Mentor | Mỗi Senior: số câu trả lời AI đã duyệt, tri thức đã duyệt / từ chối, nhiệm vụ đánh giá đã tạo |

Mọi tab đều có **lọc theo ngày**, nút **Làm mới**, **Xuất CSV** (mở bằng Excel, có tiếng Việt), sắp xếp theo cột, ô tìm kiếm. Bảng sinh viên của một môn còn lọc được theo lớp và lọc nhanh "Đã hỏi AI Tutor", "Chưa hỏi lần nào", "Tỉ lệ đúng dưới 50%".

Thêm / sửa / xóa tài khoản, môn, lớp, ghi danh đã có sẵn ở Admin > **Tài khoản** và Admin > **Đào tạo**, nên không làm lại.

## 2. Các con số được tính thế nào

| Chỉ số | Cách tính | Lấy từ |
|---|---|---|
| Số câu hỏi | Số tin nhắn của sinh viên (role STUDENT) trong các cuộc trò chuyện của môn. Cùng cách đếm với phần đánh giá thích ứng có sẵn | `ai_messages`, `ai_conversations` |
| SV đã hỏi | Số sinh viên có ít nhất 1 câu hỏi | như trên |
| Câu đã trả lời | Số câu **Kiểm tra hiểu** (câu hỏi AI Tutor đưa ra sau khi giải thích) mà sinh viên đã chọn đáp án. Mỗi câu chỉ lưu lần trả lời đầu tiên | `ai_messages.understandingCheckAttempts` |
| Đúng / Sai | So với đáp án đúng của câu đó | như trên |
| Tỉ lệ đúng | Đúng / đã trả lời x 100, làm tròn 1 số lẻ. Chưa trả lời câu nào thì hiện "-" | như trên |
| Lượt học | Số buổi học AI Tutor | `harness_sessions` |
| Số SV theo mức | Mỗi sinh viên đếm 1 lần, theo mức của **buổi học gần nhất**: Hỗ trợ cao, Tiêu chuẩn, Thử thách, Chưa xác định (buổi cũ không lưu mức) | `harness_sessions.supportLevel` |
| Nhờ giảng viên | Số câu hỏi sinh viên chuyển lên giảng viên | `question_escalations` |
| Số SV của môn | Sinh viên ghi danh, cộng thêm SV có hoạt động mà không có dòng ghi danh. Khi lọc 1 lớp thì chỉ tính SV ghi danh trong lớp đó | `course_enrollments` |

Quiz luyện tập chưa được tính vào "đúng / sai".

Giảng viên: tính theo sinh viên ghi danh trong các lớp có `class_sections.teacherId` là giảng viên đó. "Câu chuyển lên" là câu có `assignedMentorId` là giảng viên đó. "Đã xử lý" gồm COMPLETED, CLOSED, RESOLVED_INDEXED, ANSWERED_*. "Đang mở" là trạng thái còn lại, trừ CANCELLED.

Senior: câu trả lời AI có `seniorReviewerId` là Senior đó; Knowledge Candidate do Senior đó xem (INDEXED = duyệt, REJECTED = từ chối); Expert Task có `createdBy` là Senior đó.

Lọc ngày: câu hỏi theo ngày gửi, câu trả lời theo ngày trả lời, lượt học theo ngày bắt đầu, việc của Senior theo ngày duyệt hoặc ngày tạo.

## 3. API (chỉ ADMIN)

| API | Nội dung |
|---|---|
| `GET /api/learning-statistics/overview` | Tổng quan |
| `GET /api/learning-statistics/courses` | Theo môn |
| `GET /api/learning-statistics/courses/{courseId}?classId=` | 1 môn, từng sinh viên |
| `GET /api/learning-statistics/students` | Theo sinh viên |
| `GET /api/learning-statistics/students/{studentId}` | 1 sinh viên, từng môn |
| `GET /api/learning-statistics/teachers` | Theo giảng viên |
| `GET /api/learning-statistics/seniors` | Theo Senior |

Mọi API nhận thêm `from`, `to` dạng `yyyy-MM-dd` (có thể bỏ trống). Lỗi: 400 dữ liệu sai, 401 chưa đăng nhập, 403 không phải Admin, 404 không tìm thấy.

## 4. Code đã viết

### Không đụng code chính

- **Backend: không sửa file nào có sẵn.** Tất cả nằm trong package mới `com.ragapi.statistics`. Quyền Admin được kiểm tra trong controller mới, nên `SecurityConfig` giữ nguyên. Đọc dữ liệu bằng `MongoTemplate`, chỉ lấy các trường cần (không đọc nội dung tin nhắn), nên không thêm hàm vào repository có sẵn.
- **Frontend:** trang mới nằm trong thư mục mới. Chỉ **thêm dòng** vào 3 file có sẵn để gắn menu Admin, không xóa hay sửa dòng nào.

### Backend (`AI_Turtor_BE/src/main/java/com/ragapi/statistics/`, đều là file mới)

| File | Nội dung |
|---|---|
| `StatisticsDataReader.java` | Đọc dữ liệu, chỉ các trường cần, không ghi gì |
| `ActivityIndex.java` | Đếm câu hỏi, câu trả lời đúng / sai, lượt học, mức, nhờ giảng viên theo từng (sinh viên, môn) |
| `LearningStatisticsService.java` | Tính cho từng tab: tổng quan, theo môn, chi tiết môn, sinh viên, giảng viên, Senior |
| `LearningStatisticsController.java` | 7 API ở mục 3, chỉ cho ADMIN |
| `StatisticsModels.java` | Kiểu dữ liệu trả về (JSON) |

Test (`AI_Turtor_BE/src/test/java/com/ragapi/statistics/`):

- `LearningStatisticsServiceTest.java`: 8 test. Đếm câu hỏi, câu trả lời, tỉ lệ đúng, mức; lọc theo lớp; lọc ngày; danh sách môn; sinh viên; giảng viên; Senior; tổng quan.
- `LearningStatisticsControllerTest.java`: 2 test. Sinh viên, giảng viên, Senior bị chặn (403), chưa đăng nhập (401), Admin được; mã lỗi 400 / 404.

### Frontend (`Ai_Turtor_FE/src/`)

| File | Mới / sửa | Nội dung |
|---|---|---|
| `services/learningStatisticsApi.js` | Mới | Gọi 7 API |
| `features/learning-statistics/AdminLearningStatisticsPage.jsx` | Mới | Trang Admin, 5 tab |
| `features/learning-statistics/CourseStatisticsPanel.jsx` | Mới | Bảng theo môn + khung từng sinh viên |
| `features/learning-statistics/StudentCoursesTable.jsx` | Mới | Bảng các môn của 1 sinh viên |
| `features/learning-statistics/StatisticsParts.jsx` | Mới | Thanh tỉ lệ đúng, nhãn mức, thanh lọc ngày + xuất CSV, thẻ chỉ số |
| `features/learning-statistics/statisticsFormat.js` | Mới | Nhãn mức, định dạng số / ngày, sắp xếp, xuất CSV |
| `app/routes.js` | Thêm 7 dòng | Đường dẫn `/admin/learning-statistics` |
| `config/navigation.js` | Thêm 9 dòng | Mục menu "Thống kê học tập" của Admin |
| `app/workspaces/AdminWorkspace.jsx` | Thêm 1 dòng | Gắn trang vào Admin |

## 5. Đã kiểm tra

- Backend: 10 test mới đều đạt. Toàn bộ test backend (811 test, sau khi gộp phần 11/12): chỉ còn 1 test lỗi là `GuidedPracticeAndVoiceTest.keepsTheBlankWhenOnlyItsHintQuotesTheAnswer`, test này **cũng lỗi trên main**, không liên quan.
- Frontend: `eslint` sạch, contract test và unit test đạt, `vite build` thành công.
- Đã chạy app trên máy (database `tutor_team` trên máy, không phải Atlas) để người dùng tự thử.

## 6. Lưu ý

- Mỗi lần mở tab, trang đọc dữ liệu của toàn hệ thống. Dữ liệu lớn thì tải chậm hơn; có thể thêm cache sau nếu cần.
- Câu chuyển sang mentor ngoài lớp (sau khi môn kết thúc) được tính cho mentor đó, không tính cho giảng viên lớp.

## 7. Phần làm ngày 11/12 (đã đưa vào nhánh này)

Phần này làm ngày 11/12 trong bản `D:/Legaltest/Ai_Turtor_r3code` (nhánh `feat/r3-council-harness`, chưa commit). Ngày 12/12 đã đưa nguyên vào `long/features` trong một commit. Phần này **có sửa một số file của main** (ghi rõ bên dưới), vì các tính năng cần gắn vào header, menu và luồng trả lời.

### 7.1 Hồ sơ sinh viên (trang `/student/profile`)

- Sinh viên bấm vào tên mình trên header thì mở trang hồ sơ đầy đủ (trước đây chỉ có hộp "Hồ sơ & bảo mật" với họ tên và email).
- Các nhóm thông tin: cá nhân (MSSV, họ tên, ngày sinh, giới tính...), học tập (ngành, khóa, lớp, kỳ...), liên hệ, CMND/CCCD, phụ huynh, bảo hiểm y tế.
- Ai sửa được gì: sinh viên sửa thông tin cá nhân và liên hệ; trường học tập chỉ ADMIN sửa. Chỉ chính sinh viên đó hoặc ADMIN xem được hồ sơ.
- Dữ liệu nằm trong collection `student_profiles`. Sinh viên chưa có bản ghi thì các ô trống, và sinh viên tự điền qua nút sửa.
- API: `GET /api/students/{userId}/profile-details`, `PUT /api/students/{userId}/profile-details`.
- File: BE `entity/StudentProfile.java`, `dto/UpdateStudentProfileRequest.java`, `repository/StudentProfileRepository.java`, `service/student/StudentProfileService.java`, `controller/StudentProfileController.java`; FE `features/student/profile/*`, `services/studentProfileApi.js`.

### 7.2 Câu hỏi ngoài môn (giảng viên)

- Khi AI từ chối một câu vì ngoài môn, câu đó được lưu vào `harness_off_topic_questions`.
- Giảng viên có trang "Câu hỏi ngoài môn" (nhóm Hỗ trợ): xem danh sách, đánh dấu đã xem hoặc trả lời câu thuộc môn để làm dữ liệu, xuất CSV.
- API: `GET /api/teacher/off-topic-questions`, `PATCH /api/teacher/off-topic-questions/{id}`, `GET /api/teacher/off-topic-questions/export` (TEACHER, ADMIN).
- File: `harness/entity/OffTopicQuestion.java`, `harness/repository/OffTopicQuestionRepository.java`, `harness/scope/OffTopicQuestionService.java`, `controller/OffTopicQuestionController.java`; FE `features/teacher/off-topic/*`.

### 7.3 Guardrail trong file md

- Luật của AI nằm trong `AI_Turtor_BE/src/main/resources/harness/guardrails.md`, gồm 4 phần: System prompt, câu trả lời khi ngoài môn, luật phạm vi môn, luật trả lời.
- Muốn dùng bản khác mà không build lại: đặt biến `HARNESS_GUARDRAILS_FILE` là đường dẫn file. File đổi thì câu hỏi sau đọc lại, không cần khởi động lại.
- System prompt chỉ gửi kèm các câu trả lời sinh viên thấy, không gửi cho các bước kiểm tra nội bộ.
- Admin xem luật đang dùng: `GET /api/admin/guardrails`.
- File: `harness/scope/HarnessGuardrailsService.java`.

### 7.4 Ba con số trên Dashboard admin

- Dashboard admin có thêm 3 số: số câu hỏi, tỉ lệ trả lời đúng (các câu đã được duyệt), số câu ngoài môn.
- API: `GET /api/admin/dashboard/harness-summary?days=30&courseId=`.
- File: `service/admin/HarnessQualitySummaryService.java`, `services/harnessQualityApi.js`, thêm vào `features/admin/dashboard/AdminDashboard.jsx`.

### 7.5 File của main bị sửa

- BE: `SecurityConfig.java` (mở đường dẫn câu hỏi ngoài môn cho TEACHER, ADMIN), `AdminDashboardController.java`, `HarnessCollections.java`, `CourseAnswerPromptSections.java`, `TutorQueryService.java`, `TutorQueryTurn.java`, `CourseScopeGateService.java`, `OpenRouterChatService.java`.
- FE: `AuthedLayout.jsx`, `queryKeys.js`, `routes.js`, `StudentWorkspace.jsx`, `TeacherWorkspace.jsx`, `Header.jsx`, `navigation.js`, `AdminDashboard.jsx`.

### 7.6 Đã kiểm tra

- Test mới: hồ sơ sinh viên 6, câu ngoài môn 8, guardrail 8, ba con số admin 3. Đều đạt.
- Frontend sau khi gộp: `eslint` sạch, 262 unit test đạt, `vite build` thành công.
- Chưa thử với AI thật (không gọi OpenRouter khi kiểm tra).
