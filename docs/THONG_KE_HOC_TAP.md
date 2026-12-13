# Thống kê học tập và Hồ sơ sinh viên: đã làm những gì

- Nhánh: `long/features` (không merge vào main).
- Cập nhật: 13/12/2026.
- Code nền: nhánh `fix/phase3-grounded-generation` (commit `2c1641aa`).

## 1. Tóm tắt

Nhánh này thêm đúng **2 phần** so với code phase 3:

| Phần | Ai dùng | Ở đâu | Làm được gì |
|---|---|---|---|
| Thống kê học tập | Chỉ ADMIN | Menu Hệ thống > Thống kê học tập (`/admin/learning-statistics`) | Xem số liệu theo môn, sinh viên, giảng viên, Senior; lọc, tìm, xuất CSV |
| Hồ sơ sinh viên | STUDENT | Bấm vào tên trên header (`/student/profile`) | Xem và sửa hồ sơ, đổi mật khẩu |

Khối lượng: 35 file, trong đó 27 file mới (gồm 3 file test và file này) và 8 file frontend có sẵn được sửa nhẹ để gắn trang.

**Không đụng tới RAG.** Code AI (RAG, prompt, cấu hình AI) giống hệt nhánh phase 3. Backend không sửa file có sẵn nào.

### Thêm / xem / sửa / xóa

| Dữ liệu | Thêm | Xem | Sửa | Xóa |
|---|---|---|---|---|
| Thống kê | Không có | ADMIN | Không có | Không có |
| Hồ sơ sinh viên | Tự tạo khi lưu lần đầu | Chính sinh viên, ADMIN (qua API) | Sinh viên sửa trên web; ADMIN sửa qua API | Xóa được nội dung từng ô, không xóa cả hồ sơ |
| Tài khoản, môn, lớp, ghi danh | Có sẵn ở Admin > Tài khoản và Admin > Đào tạo, không làm lại | | | |

Thống kê chỉ có xem, vì số liệu được tính từ hoạt động thật của sinh viên. Sửa tay thì số liệu sẽ sai.

## 2. Phần 1: Thống kê học tập (ADMIN)

Sinh viên, giảng viên và Senior không thấy menu này. Gọi thẳng API cũng bị chặn (403).

### 2.1 Năm tab

| Tab | Xem được gì |
|---|---|
| Tổng quan | Số môn, số lớp, số tài khoản sinh viên / giảng viên / Senior; tổng câu hỏi, đúng / sai, tỉ lệ đúng, lượt học, số SV theo mức |
| Theo môn | Mỗi môn: bao nhiêu SV hỏi, số câu hỏi, đúng / sai, tỉ lệ đúng, lượt học, số SV theo mức. Bấm nút con mắt để xem **từng sinh viên** của môn |
| Sinh viên | Mỗi sinh viên: số môn, câu hỏi, đúng / sai, tỉ lệ đúng, lượt học, mức gần nhất. Bấm để xem theo từng môn |
| Giảng viên | Mỗi giảng viên: lớp phụ trách, số câu hỏi và tỉ lệ đúng của sinh viên các lớp đó, số SV theo mức, số câu được chuyển lên (đã xử lý / đang mở) |
| Senior Mentor | Mỗi Senior: số câu trả lời AI đã duyệt, tri thức đã duyệt / từ chối, nhiệm vụ đánh giá đã tạo |

Công cụ trên trang:

- Cả 5 tab: lọc theo ngày, nút Làm mới.
- Theo môn, Sinh viên, Giảng viên, Senior: sắp xếp theo cột, xuất CSV (mở bằng Excel, có tiếng Việt).
- Sinh viên, Giảng viên, Senior và bảng từng sinh viên của một môn: ô tìm kiếm.
- Bảng từng sinh viên của một môn: lọc theo lớp và lọc nhanh "Đã hỏi AI Tutor", "Chưa hỏi lần nào", "Tỉ lệ đúng dưới 50%".

### 2.2 Các con số được tính thế nào

| Chỉ số | Cách tính | Lấy từ |
|---|---|---|
| Số câu hỏi | Số tin nhắn của sinh viên trong các cuộc trò chuyện của môn | `ai_messages`, `ai_conversations` |
| SV đã hỏi | Số sinh viên có ít nhất 1 câu hỏi | như trên |
| Câu đã trả lời | Số câu **Kiểm tra hiểu** (AI Tutor hỏi lại sau khi giải thích) mà sinh viên đã chọn đáp án. Mỗi câu chỉ tính lần trả lời đầu tiên | `ai_messages.understandingCheckAttempts` |
| Đúng / Sai | Kết quả hệ thống đã chấm cho câu đó | như trên |
| Tỉ lệ đúng | Đúng / đã trả lời x 100, làm tròn 1 số lẻ. Chưa trả lời câu nào thì hiện "-" | như trên |
| Lượt học | Số buổi học AI Tutor | `harness_sessions` |
| Số SV theo mức | Mỗi sinh viên đếm 1 lần, theo mức của **buổi học gần nhất**: Hỗ trợ cao, Tiêu chuẩn, Thử thách, Chưa xác định | `harness_sessions.supportLevel` |
| Nhờ giảng viên | Số câu hỏi sinh viên chuyển lên giảng viên | `question_escalations` |
| Tổng SV của môn | Sinh viên ghi danh, cộng thêm SV có hoạt động mà không có dòng ghi danh. Khi lọc 1 lớp thì chỉ tính SV ghi danh trong lớp đó | `course_enrollments` |

Ví dụ: môn có 10 câu Kiểm tra hiểu đã trả lời, đúng 7 câu, thì tỉ lệ đúng là 7 / 10 x 100 = 70%.

- Giảng viên: tính theo sinh viên ghi danh trong các lớp có `class_sections.teacherId` là giảng viên đó. Câu chuyển lên là câu có `assignedMentorId` là giảng viên đó.
- Senior: câu trả lời AI do Senior đó duyệt, tri thức (Knowledge Candidate) do Senior đó duyệt hoặc từ chối, nhiệm vụ (Expert Task) do Senior đó tạo.
- Lọc ngày: câu hỏi theo ngày gửi, câu trả lời theo ngày trả lời, lượt học theo ngày bắt đầu, việc của Senior theo ngày duyệt hoặc ngày tạo.
- Quiz luyện tập chưa được tính vào đúng / sai.

### 2.3 API (chỉ ADMIN)

| API | Nội dung |
|---|---|
| `GET /api/learning-statistics/overview` | Tổng quan |
| `GET /api/learning-statistics/courses` | Theo môn |
| `GET /api/learning-statistics/courses/{courseId}?classId=` | 1 môn, từng sinh viên |
| `GET /api/learning-statistics/students` | Theo sinh viên |
| `GET /api/learning-statistics/students/{studentId}` | 1 sinh viên, từng môn |
| `GET /api/learning-statistics/teachers` | Theo giảng viên |
| `GET /api/learning-statistics/seniors` | Theo Senior |

Mọi API nhận thêm `from`, `to` dạng `yyyy-MM-dd` (có thể bỏ trống). Lỗi: 400 dữ liệu sai, 401 chưa đăng nhập, 403 không phải ADMIN, 404 không tìm thấy.

### 2.4 File đã viết

Backend, đều là file mới trong `AI_Turtor_BE/src/main/java/com/ragapi/statistics/`:

| File | Nội dung |
|---|---|
| `LearningStatisticsController.java` | 7 API ở trên, kiểm tra quyền ADMIN |
| `LearningStatisticsService.java` | Tính số liệu cho từng tab |
| `ActivityIndex.java` | Đếm câu hỏi, đúng / sai, lượt học, mức theo từng (sinh viên, môn) |
| `StatisticsDataReader.java` | Đọc dữ liệu từ MongoDB, chỉ lấy các trường cần, không ghi gì |
| `StatisticsModels.java` | Kiểu dữ liệu trả về (JSON) |

Frontend, đều là file mới trong `Ai_Turtor_FE/src/`:

| File | Nội dung |
|---|---|
| `features/learning-statistics/AdminLearningStatisticsPage.jsx` | Trang chính, 5 tab |
| `features/learning-statistics/CourseStatisticsPanel.jsx` | Bảng theo môn và khung từng sinh viên |
| `features/learning-statistics/StudentCoursesTable.jsx` | Bảng các môn của 1 sinh viên |
| `features/learning-statistics/StatisticsParts.jsx` | Thanh tỉ lệ đúng, nhãn mức, thanh lọc ngày, thẻ chỉ số |
| `features/learning-statistics/statisticsFormat.js` | Định dạng số / ngày, sắp xếp, xuất CSV |
| `services/learningStatisticsApi.js` | Gọi 7 API |

Code thống kê có các dòng `import com.ragapi.harness.entity...`. Đó là để **đọc** buổi học, câu chuyển lên và kết quả duyệt đã có trong database. Code này không gọi AI và không ghi dữ liệu.

## 3. Phần 2: Hồ sơ sinh viên (STUDENT)

Trước đây sinh viên bấm vào tên chỉ thấy hộp "Hồ sơ & bảo mật" với họ tên và email. Bây giờ sinh viên thấy trang hồ sơ đầy đủ. Các vai trò khác vẫn dùng hộp cũ.

### 3.1 Thông tin trên trang

| Nhóm | Các ô | Sinh viên sửa được? |
|---|---|---|
| Định danh | MSSV, họ, đệm, tên, ngày sinh, giới tính, dân tộc, tôn giáo, quốc tịch | Được, trừ MSSV |
| Khác | Cơ sở, đồng ý chia sẻ thông tin với phụ huynh, ngày tạo, ngày cập nhật | Chỉ ô đồng ý chia sẻ |
| Học thuật | Ngành, chuyên ngành, khóa, lớp, chương trình, kỳ hiện tại, hệ đào tạo, trạng thái... | Không, chỉ ADMIN (riêng lớp lấy từ ghi danh) |
| Cá nhân & liên hệ | Email, email khác, số điện thoại, điện thoại nhà, địa chỉ, tỉnh/TP, phường/xã | Được, trừ email đăng nhập |
| CMND / Hộ chiếu | Số, ngày cấp, nơi cấp, hộ chiếu, ngày hết hạn | Được |
| Phụ huynh | Họ tên, nghề, nơi làm việc, điện thoại, email, địa chỉ | Được |
| Bảo hiểm y tế | Mã BHYT, cơ sở khám chữa bệnh, ngày hiệu lực, ngày hết hiệu lực | Được |

- Nút **Cập nhật hồ sơ sinh viên**: mở form sửa.
- Nút **Đổi mật khẩu**: mở thẳng tab Bảo mật.
- Sinh viên chưa có hồ sơ thì nhiều ô trống. Lưu lần đầu thì hồ sơ được tạo.

### 3.2 Quy tắc

- Chỉ chính sinh viên đó hoặc ADMIN xem và sửa được. Người khác bị chặn (403).
- Sinh viên gửi thay đổi ô học thuật thì bị từ chối (403).
- Ngày phải đúng dạng `yyyy-MM-dd`, ngày sinh phải ở quá khứ, email phải đúng dạng, mỗi ô tối đa 300 ký tự. Sai thì báo lỗi 400.
- Hồ sơ lưu trong collection mới `student_profiles`. Họ tên, số điện thoại, địa chỉ, tỉnh/TP vẫn lưu ở tài khoản như cũ, qua API hồ sơ có sẵn.

### 3.3 API

| API | Nội dung |
|---|---|
| `GET /api/students/{userId}/profile-details` | Xem hồ sơ |
| `PUT /api/students/{userId}/profile-details` | Sửa hồ sơ, chỉ gửi các ô cần đổi |

### 3.4 File đã viết

Backend, đều là file mới trong `AI_Turtor_BE/src/main/java/com/ragapi/`:

| File | Nội dung |
|---|---|
| `controller/StudentProfileController.java` | 2 API ở trên, kiểm tra quyền |
| `service/student/StudentProfileService.java` | Kiểm tra dữ liệu, phân quyền từng ô, lưu |
| `entity/StudentProfile.java` | Cấu trúc hồ sơ trong database |
| `repository/StudentProfileRepository.java` | Đọc / ghi `student_profiles` |
| `dto/UpdateStudentProfileRequest.java` | Dữ liệu gửi lên khi sửa |

Frontend, đều là file mới trong `Ai_Turtor_FE/src/`:

| File | Nội dung |
|---|---|
| `features/student/profile/StudentProfilePage.jsx`, `.css` | Trang hồ sơ |
| `features/student/profile/StudentProfileEditModal.jsx`, `.css` | Form sửa |
| `features/student/profile/studentProfileFields.js` | Danh sách các ô và ai sửa được |
| `features/student/profile/useStudentProfileDetails.js` | Tải và lưu hồ sơ |
| `services/studentProfileApi.js` | Gọi 2 API |

## 4. File có sẵn được sửa (chỉ frontend)

| File | Sửa gì | Cho phần |
|---|---|---|
| `app/routes.js` | Thêm 2 đường dẫn | Cả hai |
| `config/navigation.js` | Thêm mục menu Thống kê học tập | Thống kê |
| `app/workspaces/AdminWorkspace.jsx` | Gắn trang Thống kê | Thống kê |
| `app/workspaces/StudentWorkspace.jsx` | Gắn trang Hồ sơ | Hồ sơ |
| `app/queryKeys.js` | Thêm 1 khóa dữ liệu | Hồ sơ |
| `app/layouts/AuthedLayout.jsx` | Sinh viên bấm tên thì mở trang Hồ sơ | Hồ sơ |
| `components/Header.jsx` | Như trên | Hồ sơ |
| `components/common/ProfileModal.jsx` | Cho phép mở thẳng tab Bảo mật | Hồ sơ |

## 5. Các bước đã làm

| Ngày | Commit | Việc |
|---|---|---|
| 11/12 | `5e2deda2` | Bản đầu: thống kê theo nhóm môn. Sau đó bỏ vì không đúng yêu cầu |
| 12/12 | `affcdde3` | Làm lại: thống kê theo từng môn |
| 12/12 | `79238f12` | Chỉ ADMIN được xem thống kê |
| 12/12 | `627d8374` | Thêm Hồ sơ sinh viên. Commit này có kèm nhầm phần RAG |
| 13/12 | `81791506` | Gỡ hết phần RAG, vì phần đó do thành viên khác phụ trách |
| 13/12 | `5e1be3a2` | Merge code phase 3 vào nhánh |
| 13/12 | `d7258790` | Sửa nút Đổi mật khẩu mở đúng tab Bảo mật |

## 6. Đã kiểm tra (13/12, sau khi merge phase 3)

| Kiểm tra | Kết quả |
|---|---|
| Test mới của 2 phần này | 16 test, đều đạt (thống kê 10, hồ sơ 6) |
| Toàn bộ test backend | 994 test, 1 lỗi, 3 bỏ qua |
| Unit test frontend | 272 đạt |
| Contract test frontend | 231 đạt |
| `eslint`, `vite build` | Không lỗi |

Test lỗi là `GuidedPracticeAndVoiceTest.keepsTheBlankWhenOnlyItsHintQuotesTheAnswer`. Test này **cũng lỗi trên main** và không liên quan đến 2 phần trên.

Chưa kiểm tra: đăng nhập và bấm thử từng trang trên trình duyệt sau khi merge phase 3.

## 7. Cách xem thử

1. Đăng nhập ADMIN, vào menu Hệ thống > Thống kê học tập. Mở tab Theo môn, bấm nút con mắt để xem từng sinh viên.
2. Đăng nhập sinh viên, bấm vào tên trên header, bấm Cập nhật hồ sơ sinh viên, điền rồi lưu.
3. Đăng nhập giảng viên hoặc Senior: không thấy menu Thống kê học tập.

## 8. Hạn chế

- ADMIN chưa có màn hình để sửa hồ sơ sinh viên, hiện chỉ sửa qua API.
- Mỗi lần mở tab, trang thống kê đọc dữ liệu toàn hệ thống. Dữ liệu lớn thì tải chậm hơn.
- Câu chuyển sang mentor ngoài lớp (sau khi môn kết thúc) được tính cho mentor đó, không tính cho giảng viên của lớp.
- Nhánh chưa có 2 commit dọn code mobile mới nhất trên main (13/12).
