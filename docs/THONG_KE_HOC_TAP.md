# Thống kê học tập và Hồ sơ sinh viên: đã làm những gì

- Nhánh: `long/features` (không merge vào main).
- Cập nhật: 15/12/2026. Thêm Hồ sơ GV và Senior, xem mục 9. Mục 1 đến 8 mô tả bản 13/12.
- Code nền: nhánh `fix/phase3-grounded-generation` (commit `2c1641aa`).

## 1. Tóm tắt

Nhánh này thêm đúng **2 phần** so với code phase 3:

| Phần | Ai dùng | Ở đâu | Làm được gì |
|---|---|---|---|
| Thống kê học tập | Chỉ ADMIN | Menu Hệ thống > Thống kê học tập (`/admin/learning-statistics`) | Xem số liệu theo môn, sinh viên, giảng viên, Senior; lọc, tìm, xuất CSV |
| Hồ sơ sinh viên | STUDENT | Bấm vào tên trên header (`/student/profile`) | Xem hồ sơ của mình, sửa thông tin cá nhân, xem và lọc các môn đang học, đổi mật khẩu |
| | ADMIN | Menu Hệ thống > Hồ sơ sinh viên (`/admin/student-profiles`) | Xem, tạo, sửa, xóa hồ sơ của mọi sinh viên |

Khối lượng: 56 file, trong đó 44 file mới (gồm 10 file test và file này), 11 file frontend có sẵn được sửa nhẹ để gắn trang và 1 file backend có sẵn được sửa quyền truy cập.

**Không đụng tới RAG.** Code AI (RAG, prompt, cấu hình AI) giống hệt nhánh phase 3. Backend chỉ sửa 1 file có sẵn là `UserController.java` (API tài khoản, không liên quan AI).

### Thêm / xem / sửa / xóa

| Dữ liệu | Thêm | Xem | Sửa | Xóa |
|---|---|---|---|---|
| Thống kê | Không có | ADMIN | Không có | Không có |
| Hồ sơ sinh viên | ADMIN bấm Tạo hồ sơ, hoặc sinh viên lưu lần đầu | ADMIN xem mọi sinh viên, sinh viên xem của mình | ADMIN sửa mọi ô, sinh viên sửa các ô được phép | Chỉ ADMIN xóa cả hồ sơ. Sinh viên chỉ xóa nội dung từng ô |
| Tài khoản, môn, lớp, ghi danh | Có sẵn ở Admin > Tài khoản và Admin > Đào tạo, không làm lại | | | |

Thống kê chỉ có xem, vì số liệu được tính từ hoạt động thật của sinh viên. Sửa tay thì số liệu sẽ sai.

## 2. Phần 1: Thống kê học tập (ADMIN)

Sinh viên, giảng viên và Senior không thấy menu này. Gọi thẳng API cũng bị chặn (403). Sinh viên chỉ xem được số liệu các môn của chính mình, ở trang Hồ sơ (mục 3.2).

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

## 3. Phần 2: Hồ sơ sinh viên (STUDENT và ADMIN)

Trước đây sinh viên bấm vào tên chỉ thấy hộp "Hồ sơ & bảo mật" với họ tên và email. Bây giờ sinh viên thấy trang hồ sơ đầy đủ. Các vai trò khác vẫn dùng hộp cũ.

### 3.1 Thông tin trên trang

| Nhóm | Các ô | Sinh viên sửa được? |
|---|---|---|
| Định danh | MSSV, họ, đệm, tên, ngày sinh, giới tính, dân tộc, tôn giáo, quốc tịch | Được, trừ MSSV và họ tên |
| Khác | Cơ sở, ngày tạo, ngày cập nhật | Không |
| Học thuật | Ngành, chuyên ngành, khóa, lớp, mã chương trình, mô tả, kỳ hiện tại, hệ đào tạo, trạng thái, trạng thái vào/ra, khởi tạo kỳ | Không, chỉ ADMIN (riêng lớp lấy từ ghi danh) |
| Cá nhân & liên hệ | Email, email khác, số điện thoại, điện thoại nhà, địa chỉ theo sổ hộ khẩu, tỉnh/TP, phường/xã | Số điện thoại, địa chỉ, tỉnh/TP, phường/xã |

ADMIN sửa được mọi ô trong bảng trên, trừ MSSV, email đăng nhập, lớp, ngày tạo và ngày cập nhật.

**Theo yêu cầu của nhóm, hồ sơ không thêm: CMND/CCCD, hộ chiếu, bảo hiểm y tế, thông tin phụ huynh.** Hệ thống không hiện và không lưu các thông tin này.

- Nút **Cập nhật hồ sơ sinh viên**: mở form sửa, chỉ có 9 ô sinh viên được sửa. Đầu form hiện MSSV và họ tên để đối chiếu.
- Giới tính, dân tộc, tôn giáo, tỉnh/TP chọn từ danh sách (54 dân tộc, 34 tỉnh/thành phố). Phường/xã nhập tay.
- Header: MSSV hiện ngay dưới tên sinh viên. Các vai trò khác không đổi.
- Nút **Đổi mật khẩu**: chỉ mở form đổi mật khẩu, không còn tab Hồ sơ.
- Thẻ **Đã điền x/9 ô**: cho biết còn thiếu ô nào, theo từng nhóm. Chỉ đếm các ô sinh viên tự sửa được.
- Tải hồ sơ lỗi thì trang báo lỗi, không hiện như hồ sơ trống.
- Sinh viên chưa có hồ sơ thì nhiều ô trống. Lưu lần đầu thì hồ sơ được tạo.

### 3.2 Bảng Học phần đang ghi danh

Cuối trang hồ sơ của sinh viên. Mỗi dòng là một môn: mã môn, tên môn, lớp, trạng thái, ngày ghi danh, số câu đã hỏi, tỉ lệ đúng.

| Bộ lọc | Cách dùng |
|---|---|
| Tìm môn | Gõ mã môn, tên môn hoặc lớp. Không cần gõ dấu |
| Trạng thái | Đang học, Đã hoàn thành |
| Ngày ghi danh | Từ ngày, đến ngày (tính cả 2 ngày đó) |
| Tỉ lệ đúng | Dưới 50%, từ 50% đến dưới 70%, từ 70% trở lên, chưa trả lời câu nào |

- Tỉ lệ đúng = số câu Kiểm tra hiểu trả lời đúng / số câu đã trả lời của môn đó, cùng cách tính với trang thống kê của ADMIN.
- Tên môn lấy từ bảng môn học, vì dữ liệu ghi danh không lưu tên môn.
- Bảng không có cột Học kỳ. Hệ thống không lưu học kỳ cho môn học và ghi danh: chức năng quản lý học kỳ đã được gỡ khỏi main ngày 19/11 (commit `d94b4209`).

### 3.3 Trang quản lý của ADMIN

Danh sách mọi sinh viên, cho biết ai đã có hồ sơ và ai chưa.

| Việc | Cách làm |
|---|---|
| Tìm, lọc | Tìm theo MSSV, họ tên, email, ngành, khóa. Lọc Đã có / Chưa có hồ sơ |
| Xem | Nút con mắt: mở toàn bộ hồ sơ |
| Tạo | Nút dấu cộng, ở sinh viên chưa có hồ sơ |
| Sửa | Nút bút chì: sửa được mọi ô, gồm cả ô học thuật (ngành, khóa, kỳ...) và Cơ sở |
| Xóa | Nút thùng rác, có hỏi lại trước khi xóa |

Xóa hồ sơ chỉ xóa bản ghi trong `student_profiles`. Tài khoản, ghi danh và lịch sử học vẫn giữ nguyên. Hồ sơ đã xóa không khôi phục được.

### 3.4 Quy tắc

- Chỉ chính sinh viên đó hoặc ADMIN xem và sửa được. Danh sách và xóa chỉ dành cho ADMIN. Người khác bị chặn (403).
- API tài khoản (xem, sửa thông tin, đổi mật khẩu) cũng chỉ cho chính chủ hoặc ADMIN. Đổi mật khẩu vẫn phải nhập đúng mật khẩu hiện tại.
- Form sửa chỉ cho lưu khi đã tải xong hồ sơ cũ, để không ghi đè dữ liệu cũ bằng ô trống.
- Sinh viên gửi thay đổi ô của ADMIN (học thuật, cơ sở, email khác, điện thoại nhà) thì bị từ chối (403), không lưu gì.
- Số điện thoại: bắt đầu bằng 0 (10 hoặc 11 chữ số) hoặc +84. Dấu cách, dấu chấm, dấu gạch được tự bỏ khi lưu.
- Ngày sinh phải trước hôm nay.
- Email phải đúng dạng, mỗi ô tối đa 300 ký tự.
- Form báo lỗi ngay tại ô nhập sai. Backend cũng kiểm tra và trả lỗi 400, trừ ô Số điện thoại chính: ô này lưu qua API tài khoản có sẵn nên chỉ được kiểm tra trên web.
- Hồ sơ lưu trong collection mới `student_profiles`. Họ tên, số điện thoại, địa chỉ, tỉnh/TP vẫn lưu ở tài khoản như cũ, qua API hồ sơ có sẵn.

### 3.5 API

| API | Nội dung |
|---|---|
| `GET /api/students/{userId}/profile-details` | Xem hồ sơ |
| `PUT /api/students/{userId}/profile-details` | Tạo hoặc sửa hồ sơ |
| `GET /api/students/{userId}/course-progress` | Tên môn, số câu hỏi, tỉ lệ đúng từng môn của sinh viên đó (chính chủ hoặc ADMIN) |
| `GET /api/admin/student-profiles` | Danh sách sinh viên và hồ sơ (chỉ ADMIN) |
| `DELETE /api/admin/student-profiles/{userId}` | Xóa hồ sơ (chỉ ADMIN) |

### 3.6 File đã viết

Backend, đều là file mới trong `AI_Turtor_BE/src/main/java/com/ragapi/`:

| File | Nội dung |
|---|---|
| `controller/StudentProfileController.java` | API xem và sửa, kiểm tra quyền |
| `controller/AdminStudentProfileController.java` | API danh sách và xóa cho ADMIN |
| `service/student/AdminStudentProfileService.java` | Lấy danh sách, xóa hồ sơ |
| `service/student/StudentProfileService.java` | Kiểm tra dữ liệu, phân quyền từng ô, lưu |
| `entity/StudentProfile.java` | Cấu trúc hồ sơ trong database |
| `repository/StudentProfileRepository.java` | Đọc / ghi `student_profiles` |
| `dto/UpdateStudentProfileRequest.java` | Dữ liệu gửi lên khi sửa |
| `statistics/StudentCourseProgressController.java` | API số liệu từng môn của một sinh viên |

Frontend, đều là file mới trong `Ai_Turtor_FE/src/`:

| File | Nội dung |
|---|---|
| `features/admin/student-profiles/AdminStudentProfilesPage.jsx` | Trang quản lý của ADMIN |
| `features/student/profile/StudentProfilePage.jsx`, `.css` | Trang hồ sơ của sinh viên |
| `features/student/profile/StudentProfileEditModal.jsx`, `.css` | Form sửa, dùng chung cho sinh viên và ADMIN |
| `features/student/profile/studentProfileFields.js` | Danh sách các ô và ai sửa được |
| `features/student/profile/studentProfileOptions.js` | Danh sách dân tộc, tôn giáo, tỉnh/thành phố |
| `features/student/profile/EnrolledCourses.jsx` | Bảng Học phần đang ghi danh và bộ lọc |
| `features/student/profile/enrollmentFilters.js` | Quy tắc lọc của bảng |
| `features/student/profile/ProfileCompletion.jsx` | Thẻ Đã điền x/9 ô |
| `features/student/profile/studentProfileRules.js` | Quy tắc nhập và đếm ô còn thiếu |
| `features/student/profile/studentProfileFormat.js` | Tách họ tên, định dạng ngày |
| `features/student/profile/useStudentProfileDetails.js` | Tải và lưu hồ sơ |
| `services/studentProfileApi.js` | Gọi 5 API |

## 4. File có sẵn được sửa

Frontend, trong `Ai_Turtor_FE/src/`:

| File | Sửa gì | Cho phần |
|---|---|---|
| `app/routes.js` | Thêm 3 đường dẫn | Cả hai |
| `config/navigation.js` | Thêm 2 mục menu ADMIN: Hồ sơ sinh viên, Thống kê học tập | Cả hai |
| `app/workspaces/AdminWorkspace.jsx` | Gắn 2 trang ADMIN | Cả hai |
| `app/workspaces/StudentWorkspace.jsx` | Gắn trang Hồ sơ | Hồ sơ |
| `app/queryKeys.js` | Thêm 2 khóa dữ liệu | Hồ sơ |
| `app/layouts/AuthedLayout.jsx` | Sinh viên bấm tên thì mở trang Hồ sơ; lấy MSSV cho header | Hồ sơ |
| `components/Header.jsx` | Như trên; hiện MSSV dưới tên sinh viên | Hồ sơ |
| `app/layouts/AppShell.css` | Kiểu hiển thị tên và MSSV của sinh viên trên header | Hồ sơ |
| `components/MobileNavigationDrawer.jsx` | Hiện MSSV trong menu trên màn hình nhỏ | Hồ sơ |
| `components/common/ProfileModal.jsx` | Sinh viên chỉ thấy form đổi mật khẩu; sửa lỗi đổi mật khẩu | Hồ sơ |
| `services/profileApi.js` | Nhập sai mật khẩu hiện tại thì báo lỗi, không bị đăng xuất | Hồ sơ |

Backend, trong `AI_Turtor_BE/src/main/java/com/ragapi/`:

| File | Sửa gì | Cho phần |
|---|---|---|
| `controller/UserController.java` | 4 API dưới đây chỉ cho chính chủ hoặc ADMIN, người khác bị chặn (403) | Hồ sơ |

- `GET /api/users/{userId}/profile`
- `GET /api/users/profile?userId=`
- `PUT /api/users/{userId}/profile`
- `PUT /api/users/{userId}/password`

Trước đó, ai đăng nhập cũng xem và sửa được thông tin của tài khoản khác. Web và mobile chỉ gọi các API này cho tài khoản đang đăng nhập, trừ trang quản lý của ADMIN, nên không bị ảnh hưởng.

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
| 13/12 | `bedcb3aa` | Thêm trang ADMIN quản lý hồ sơ sinh viên (xem, tạo, sửa, xóa) |
| 13/12 | `f7f3e7a1` | Kiểm tra số điện thoại, CCCD, ngày; che CCCD; báo ô còn thiếu |
| 13/12 | `8962fa4b` | Sửa lỗi có sẵn: đổi mật khẩu trên web không dùng được, vì web gửi `oldPassword` còn backend đọc `currentPassword` |
| 13/12 | `48caece6` | Sửa lỗi có sẵn: API tài khoản không kiểm tra người gọi có phải chủ tài khoản không |
| 13/12 | `291a46c7` | Bảng học phần: thêm tìm kiếm, bộ lọc, tên môn, số câu hỏi, tỉ lệ đúng; bỏ cột Học kỳ. Cho sinh viên sửa phần Học thuật |
| 13/12 | `1f21c6ae` | Bỏ 5 ô học thuật không dùng: 7 năm, Ngành cũ, Loại tài chính, Mã thi, Bằng tốt nghiệp THPT |
| 13/12 | `ae726fd0` | Sinh viên chỉ sửa 16 ô thông tin cá nhân, các ô khác chỉ ADMIN sửa. Hộp Đổi mật khẩu bỏ tab Hồ sơ |
| 13/12 | `68125009` | Bỏ CMND/CCCD, hộ chiếu, bảo hiểm y tế, thông tin phụ huynh, vì nhóm yêu cầu không thêm. Sinh viên còn sửa 9 ô. Hiện MSSV dưới tên trên header |

## 6. Đã kiểm tra (13/12, sau khi merge phase 3)

| Kiểm tra | Kết quả |
|---|---|
| Test backend mới của 2 phần này | 29 test, đều đạt (thống kê 14, hồ sơ 11, quyền tài khoản 4) |
| Test giao diện mới | 18 test, đều đạt (trang quản lý của ADMIN 4, trang sinh viên 10, đổi mật khẩu 2, MSSV trên header 2) |
| Toàn bộ test backend | 1007 test, 1 lỗi, 3 bỏ qua |
| Unit test frontend | 290 đạt |
| Contract test frontend | 231 đạt |
| `eslint`, `vite build` | Không lỗi |

Test lỗi là `GuidedPracticeAndVoiceTest.keepsTheBlankWhenOnlyItsHintQuotesTheAnswer`. Test này **cũng lỗi trên main** và không liên quan đến 2 phần trên.

Trang hồ sơ sinh viên đã xem trên trình duyệt với dữ liệu giả (nền sáng, nền tối, điện thoại, nhập sai, tải lỗi). Chưa thử bằng tài khoản thật.

## 7. Cách xem thử

1. Đăng nhập ADMIN, vào menu Hệ thống > Thống kê học tập. Mở tab Theo môn, bấm nút con mắt để xem từng sinh viên.
2. Đăng nhập sinh viên, bấm vào tên trên header, bấm Cập nhật hồ sơ sinh viên, điền rồi lưu. Kéo xuống cuối trang, thử các bộ lọc của bảng Học phần đang ghi danh.
3. Đăng nhập ADMIN, vào Hệ thống > Hồ sơ sinh viên. Chọn một sinh viên, sửa ngành và cơ sở rồi lưu. Đăng nhập lại bằng sinh viên đó để thấy ngành và cơ sở mới.
4. Vẫn ở trang đó, xóa hồ sơ của một sinh viên thử. Cột Hồ sơ đổi thành Chưa có.
5. Đăng nhập giảng viên hoặc Senior: không thấy 2 menu trên.

## 8. Hạn chế

- Lỗi quyền của API tài khoản mới được sửa ở nhánh này. Main vẫn còn lỗi.
- Sinh viên không tự xóa được cả hồ sơ, chỉ xóa được nội dung từng ô.
- Họ tên: web không cho sinh viên sửa, nhưng app mobile vẫn cho sửa qua API tài khoản có sẵn.
- Mỗi lần mở tab, trang thống kê đọc dữ liệu toàn hệ thống. Dữ liệu lớn thì tải chậm hơn.
- Câu chuyển sang mentor ngoài lớp (sau khi môn kết thúc) được tính cho mentor đó, không tính cho giảng viên của lớp.
- Nhánh chưa có 2 commit dọn code mobile mới nhất trên main (13/12).

## 9. Hồ sơ Teacher và Senior (15/12)

Một trang chung cho cả hai vai trò, cùng bố cục với trang sinh viên.

### 9.1 Mở ở đâu

| Vai trò | Ở đâu | Làm được gì |
|---|---|---|
| Giảng viên | Bấm vào tên trên header (`/teacher/profile`) | Xem hồ sơ, sửa thông tin cá nhân, đổi mật khẩu |
| Senior | Bấm vào tên trên header (`/senior/profile`) | Như giảng viên |
| ADMIN | Menu Hệ thống > Hồ sơ GV và Senior (`/admin/staff-profiles`) | Xem, tạo, sửa, xóa; tìm và lọc theo vai trò, theo đã có hoặc chưa có hồ sơ |

Menu "Hồ sơ giảng viên" có sẵn là trang import giảng viên, không đổi.

### 9.2 Thông tin trên trang

| Nhóm | Các ô | Chủ hồ sơ sửa được? |
|---|---|---|
| Định danh | Mã cán bộ, họ và tên, học vị, ngày sinh, giới tính, quốc tịch | Được, trừ mã, họ tên, học vị |
| Công tác | Cơ sở, bộ môn, chức danh, loại hợp đồng, ngày vào trường, trạng thái | Không, chỉ ADMIN |
| Chuyên môn | Chuyên ngành, học vị, nơi đào tạo, năm tốt nghiệp, số năm kinh nghiệm, chức vụ, hướng nghiên cứu, môn giảng dạy | Được, trừ học vị và chức vụ |
| Liên hệ | Email trường, email khác, số điện thoại, phòng làm việc, giờ tiếp sinh viên | Được, trừ email trường |
| Giới thiệu ngắn | Một đoạn văn, tối đa 1000 ký tự trên web | Được |

Cuối trang là phần chỉ xem:

- Giảng viên: số câu hỏi đã trả lời, số câu đang chờ, bảng lớp được phân công (môn, lớp, số sinh viên, trạng thái).
- Senior: số câu trả lời AI đã duyệt, nhiệm vụ đánh giá đã tạo, tri thức đã duyệt và đã từ chối.

Cách tính giống trang Thống kê học tập, tính trên toàn thời gian.

### 9.3 Quy tắc

- Chỉ chủ hồ sơ hoặc ADMIN xem và sửa được. Danh sách và xóa chỉ dành cho ADMIN. Người khác bị chặn (403).
- Chủ hồ sơ gửi thay đổi ô của ADMIN thì bị từ chối (403), không lưu gì.
- Số năm kinh nghiệm là số nguyên từ 0 đến 60. Năm tốt nghiệp từ 1950 đến năm nay. Ngày, email, số điện thoại kiểm tra như hồ sơ sinh viên.
- Hồ sơ lưu ở collection mới `staff_profiles`. Không dùng `mentors`, vì `mentors` được dùng để chuyển câu hỏi cho giảng viên.
- Xóa hồ sơ không xóa tài khoản. Hồ sơ đã xóa không khôi phục được.

### 9.4 API

| API | Nội dung |
|---|---|
| `GET /api/staff/{userId}/profile-details` | Xem hồ sơ |
| `PUT /api/staff/{userId}/profile-details` | Tạo hoặc sửa hồ sơ |
| `GET /api/staff/{userId}/work-summary` | Lớp và câu hỏi của giảng viên, hoặc số liệu duyệt của Senior |
| `GET /api/admin/staff-profiles` | Danh sách Teacher, Senior và hồ sơ (chỉ ADMIN) |
| `DELETE /api/admin/staff-profiles/{userId}` | Xóa hồ sơ (chỉ ADMIN) |

### 9.5 Lỗi có sẵn đã sửa

Mỗi lần backend khởi động, họ tên và số điện thoại của giảng viên bị ghi đè từ `mentors`, nên số vừa đổi quay về số cũ. Bây giờ khi lưu tài khoản giảng viên hoặc Senior, `UserService` cập nhật luôn bản ghi trong `mentors`.

### 9.6 Tài khoản ADMIN

ADMIN bấm vào tên trên header để mở `/admin/profile`: xem tài khoản, sửa họ tên và số điện thoại, đổi mật khẩu, xem số liệu hệ thống và mở danh sách tương ứng. Hộp "Hồ sơ & bảo mật" cũ đã bỏ. Trang dùng API tài khoản có sẵn.

### 9.7 Code dùng chung với hồ sơ sinh viên

| File | Nội dung |
|---|---|
| `service/profile/ProfileFieldRules.java` | Kiểm tra và làm sạch giá trị từng ô |
| `features/profile/ProfileEditModal.jsx` | Form sửa hồ sơ |
| `features/profile/ProfileTiles.jsx` | Ô thông tin và khung nhóm |

### 9.7 Đã kiểm tra

| Kiểm tra | Kết quả |
|---|---|
| Toàn bộ test backend | 1017 test, 0 lỗi, 3 bỏ qua |
| Unit test frontend | 298 đạt |
| Contract test frontend | 231 đạt |
| `eslint`, `vite build` | Không lỗi |

Các ô được đề xuất theo dữ liệu hệ thống, chưa đối chiếu với mẫu hồ sơ của trường.
