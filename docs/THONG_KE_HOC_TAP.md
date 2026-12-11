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

- Backend: 10 test mới đều đạt. Toàn bộ test backend: chỉ còn 1 test lỗi là `GuidedPracticeAndVoiceTest.keepsTheBlankWhenOnlyItsHintQuotesTheAnswer`, test này **cũng lỗi trên main**, không liên quan.
- Frontend: `eslint` sạch, contract test và unit test đạt, `vite build` thành công.
- Đã chạy app trên máy (database `tutor_team` trên máy, không phải Atlas) để người dùng tự thử.

## 6. Lưu ý

- Mỗi lần mở tab, trang đọc dữ liệu của toàn hệ thống. Dữ liệu lớn thì tải chậm hơn; có thể thêm cache sau nếu cần.
- Câu chuyển sang mentor ngoài lớp (sau khi môn kết thúc) được tính cho mentor đó, không tính cho giảng viên lớp.
