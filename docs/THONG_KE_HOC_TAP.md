# Thống kê học tập (nhánh long/features)

Ngày: 12/12/2026. Code lấy từ main mới nhất (ef12181a), làm trên nhánh `long/features`, không merge vào main.

## 1. Đã làm gì

Thêm các trang **thống kê học tập** cho cả 4 vai trò. Tất cả chỉ **đọc** dữ liệu, không sửa, không xóa dữ liệu nào.

| Vai trò | Menu | Xem được gì |
|---|---|---|
| Sinh viên | Học tập > **Thống kê học tập** | Của chính mình: theo từng môn, số câu đã hỏi, số câu Kiểm tra hiểu đã trả lời, đúng, sai, tỉ lệ đúng, lượt học, mức hiện tại |
| Giảng viên | Giảng dạy > **Thống kê theo môn** | Chỉ các môn và lớp mình dạy. Mỗi môn: bao nhiêu SV hỏi, đúng / sai, tỉ lệ đúng, số SV theo mức. Bấm vào môn để xem **từng sinh viên** |
| Senior Mentor | Thống kê > **Thống kê theo môn** | Giống giảng viên nhưng xem **tất cả** môn và lớp |
| Admin | Hệ thống > **Thống kê học tập** | 5 tab: Tổng quan, Theo môn, Sinh viên, Giảng viên, Senior Mentor |

Mọi trang đều có: **lọc theo ngày** (từ ngày, đến ngày), nút **Làm mới**, nút **Xuất CSV** (mở được bằng Excel, có tiếng Việt), sắp xếp theo cột.

Trong bảng từng sinh viên của một môn còn có: lọc theo lớp, tìm theo mã SV / họ tên / email, lọc nhanh "Đã hỏi AI Tutor", "Chưa hỏi lần nào", "Tỉ lệ đúng dưới 50%".

### Về CRUD

Phần thêm / sửa / xóa đã có sẵn trong code chính, nên **không làm lại** (tránh trùng và tránh sửa code chính):

- Tài khoản sinh viên, giảng viên, Senior Mentor, admin: Admin > **Tài khoản** (xem, sửa, xóa; tạo tài khoản mới đã bị bỏ ở main từ trước).
- Môn học, lớp, ghi danh, tài liệu: Admin > **Đào tạo**.

Trang thống kê chỉ đọc dữ liệu, nên không có thêm / sửa / xóa.

## 2. Các con số được tính thế nào

Tất cả lấy từ dữ liệu hệ thống đang lưu, không có số nào tự đặt ra.

| Chỉ số | Cách tính | Lấy từ |
|---|---|---|
| Số câu hỏi | Số tin nhắn của sinh viên (role STUDENT) trong các cuộc trò chuyện của môn. Cùng cách đếm với phần đánh giá thích ứng có sẵn | `ai_messages`, `ai_conversations` |
| SV đã hỏi | Số sinh viên có ít nhất 1 câu hỏi | như trên |
| Câu đã trả lời | Số câu **Kiểm tra hiểu** sinh viên đã chọn đáp án. Mỗi câu chỉ lưu lần trả lời đầu tiên | `ai_messages.understandingCheckAttempts` |
| Đúng / Sai | Câu trả lời đúng / sai so với đáp án | như trên |
| Tỉ lệ đúng | Đúng / đã trả lời x 100, làm tròn 1 số lẻ. Chưa trả lời câu nào thì hiện "-" | như trên |
| Lượt học | Số buổi học AI Tutor | `harness_sessions` |
| Số SV theo mức | Mỗi sinh viên đếm 1 lần, theo mức của **buổi học gần nhất**: Hỗ trợ cao, Tiêu chuẩn, Thử thách, Chưa xác định (buổi học cũ không lưu mức) | `harness_sessions.supportLevel` |
| Nhờ giảng viên | Số câu hỏi sinh viên chuyển lên giảng viên | `question_escalations` |
| Số SV (tổng) | Sinh viên ghi danh trong môn / lớp. Với Senior và Admin, cộng thêm SV có hoạt động mà không có dòng ghi danh | `course_enrollments` |

Giảng viên:

- **SV, câu hỏi, tỉ lệ đúng**: của sinh viên ghi danh trong các lớp giảng viên phụ trách (`class_sections.teacherId`).
- **Câu chuyển lên**: câu được giao cho giảng viên (`assignedMentorId`). "Đã xử lý" = COMPLETED, CLOSED, RESOLVED_INDEXED hoặc ANSWERED_*. "Đang mở" = trạng thái còn lại, trừ CANCELLED.

Senior Mentor:

- **Duyệt câu trả lời AI**: số bản đánh giá câu trả lời AI có `seniorReviewerId` là senior đó.
- **Tri thức đã duyệt / từ chối**: Knowledge Candidate do senior đó xem, trạng thái INDEXED / REJECTED.
- **Nhiệm vụ đánh giá đã tạo**: Expert Task có `createdBy` là senior đó.

Lọc theo ngày: câu hỏi theo ngày gửi, câu trả lời theo ngày trả lời, lượt học theo ngày bắt đầu, việc của Senior theo ngày duyệt hoặc ngày tạo.

## 3. Phân quyền

| API | Ai được gọi |
|---|---|
| `GET /api/learning-statistics/me` | Mọi người đã đăng nhập, chỉ xem của chính mình |
| `GET /api/learning-statistics/courses` | Giảng viên (chỉ lớp mình dạy), Senior Mentor, Admin |
| `GET /api/learning-statistics/courses/{courseId}?classId=` | Như trên. Giảng viên mở lớp không phải của mình: 403 |
| `GET /api/learning-statistics/overview` | Admin |
| `GET /api/learning-statistics/students` và `/students/{studentId}` | Admin |
| `GET /api/learning-statistics/teachers` | Admin |
| `GET /api/learning-statistics/seniors` | Admin |

Mọi API nhận thêm `from`, `to` dạng `yyyy-MM-dd` (có thể bỏ trống). Lỗi: 400 dữ liệu sai, 401 chưa đăng nhập, 403 không có quyền, 404 không tìm thấy.

Quyền được kiểm tra **trong controller mới**, nên **không sửa `SecurityConfig`** của code chính.

## 4. Code đã viết

### Không đụng code chính

- **Backend: không sửa file nào có sẵn.** Toàn bộ nằm trong package mới `com.ragapi.statistics`.
- Đọc dữ liệu bằng `MongoTemplate` với danh sách trường cần thiết, nên không thêm hàm vào repository có sẵn và không đọc nội dung tin nhắn.
- **Frontend:** trang mới nằm trong thư mục mới. Chỉ **thêm dòng** vào 6 file để gắn menu và đường dẫn. Riêng thứ tự menu Senior thì sửa 1 dòng có sẵn (thêm mục mới vào cuối).

### Backend (`AI_Turtor_BE/src/main/java/com/ragapi/statistics/`, tất cả là file mới)

| File | Nội dung |
|---|---|
| `StatisticsDataReader.java` | Đọc dữ liệu chỉ các trường cần (không đọc nội dung tin nhắn), không ghi gì |
| `ActivityIndex.java` | Đếm câu hỏi, câu trả lời đúng / sai, lượt học, mức, nhờ giảng viên theo từng (sinh viên, môn) |
| `LearningStatisticsService.java` | Tính cho từng trang: tổng quan, theo môn, chi tiết môn, sinh viên, giảng viên, senior. Giới hạn giảng viên theo lớp mình dạy |
| `LearningStatisticsController.java` | 8 API ở mục 3, kiểm tra vai trò |
| `StatisticsModels.java` | Kiểu dữ liệu trả về (JSON) |

Test (`AI_Turtor_BE/src/test/java/com/ragapi/statistics/`):

- `LearningStatisticsServiceTest.java`: 8 test. Đếm câu hỏi, câu trả lời, tỉ lệ đúng, mức; giảng viên chỉ thấy lớp mình; lọc ngày; sinh viên; giảng viên; senior; tổng quan.
- `LearningStatisticsControllerTest.java`: 3 test. Quyền theo vai trò; mã lỗi 400 / 403 / 404.

### Frontend (`Ai_Turtor_FE/src/`)

| File | Mới / sửa | Nội dung |
|---|---|---|
| `services/learningStatisticsApi.js` | Mới | Gọi 8 API |
| `features/learning-statistics/statisticsFormat.js` | Mới | Nhãn mức, định dạng số / ngày, sắp xếp, xuất CSV |
| `features/learning-statistics/StatisticsParts.jsx` | Mới | Thanh tỉ lệ đúng, nhãn mức, thanh lọc ngày + xuất CSV, thẻ chỉ số |
| `features/learning-statistics/CourseStatisticsPanel.jsx` | Mới | Bảng theo môn + khung chi tiết từng sinh viên |
| `features/learning-statistics/CourseStatisticsPage.jsx` | Mới | Trang của Giảng viên và Senior |
| `features/learning-statistics/StudentCoursesTable.jsx` | Mới | Bảng các môn của 1 sinh viên |
| `features/learning-statistics/StudentLearningStatisticsPage.jsx` | Mới | Trang của Sinh viên |
| `features/learning-statistics/AdminLearningStatisticsPage.jsx` | Mới | Trang của Admin, 5 tab |
| `app/routes.js` | Thêm dòng | 4 đường dẫn mới |
| `config/navigation.js` | Thêm dòng | 4 mục menu mới |
| `app/workspaces/StudentWorkspace.jsx`, `TeacherWorkspace.jsx`, `SeniorWorkspace.jsx`, `AdminWorkspace.jsx` | Thêm 1 dòng mỗi file | Gắn trang vào từng vai trò |

Đường dẫn: `/student/learning-statistics`, `/teacher/course-statistics`, `/senior/course-statistics`, `/admin/learning-statistics`.

## 5. Đã kiểm tra

- Backend: 11 test mới đều đạt. Chạy toàn bộ (clean build) 787 test: chỉ 1 test lỗi là `GuidedPracticeAndVoiceTest.keepsTheBlankWhenOnlyItsHintQuotesTheAnswer`, test này **cũng lỗi trên main** chưa sửa, không liên quan.
- Frontend: `eslint` sạch, 230 contract test và 262 unit test đạt, `vite build` thành công.
- **Chưa chạy thử** toàn bộ app (backend + MongoDB + web) với dữ liệu thật.

## 6. Lưu ý

- Trang Admin (tab Sinh viên, Giảng viên, Tổng quan) đọc dữ liệu của toàn hệ thống mỗi lần mở. Dữ liệu lớn thì tải sẽ chậm hơn. Có thể thêm cache sau nếu cần.
- "Câu chuyển lên" của giảng viên dựa vào `assignedMentorId`. Câu chuyển sang mentor ngoài lớp (sau khi môn kết thúc) được tính cho mentor đó, không tính cho giảng viên lớp.
- Code cũ "nhóm môn" (commit 5e2deda2) đã được bỏ, vì yêu cầu là thống kê theo từng môn.
