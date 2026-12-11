# Thống kê nhóm môn và CRUD nhóm môn (nhánh long/features)

Ngày: 11/12/2026. Code lấy từ main mới nhất (ef12181a), làm trên nhánh `long/features`, không merge vào main.

## 1. Đã làm gì

Trước đây hệ thống chưa có khái niệm "nhóm môn". Nhánh này thêm:

1. **Nhóm môn (SubjectGroup)**: một nhóm gồm nhiều môn học, ví dụ nhóm "Lập trình" gồm PRF192, PRO192.
2. **CRUD đầy đủ** cho nhóm môn: tạo, xem danh sách, xem chi tiết, sửa, xóa.
3. **Thống kê** cho từng nhóm môn và từng môn trong nhóm:
   - **Lượt học**: số buổi học AI Tutor (bảng `harness_sessions`) của các môn trong nhóm.
   - **Hoàn thành**: số buổi học có trạng thái COMPLETED.
   - **Người học**: số sinh viên khác nhau đã có ít nhất 1 buổi học.
   - **Đã ghi danh**: số sinh viên khác nhau trong `course_enrollments` của các môn trong nhóm.
   - **Số học sinh theo mức**: Hỗ trợ cao (HIGH_SUPPORT), Tiêu chuẩn (STANDARD), Thử thách (CHALLENGE), Chưa xác định (buổi học cũ không có mức).
   - Lọc theo khoảng ngày (từ ngày, đến ngày), tính theo ngày bắt đầu buổi học.
4. **Phân quyền**: Teacher, Senior Mentor và Admin đều có CRUD đầy đủ. Student không được gọi các API này.
5. **Giao diện web**: trang "Thống kê nhóm môn" có trong menu của cả 3 vai trò.

### Cách đếm mức học

- Mỗi sinh viên chỉ được đếm **1 lần**, theo mức của **buổi học gần nhất** (theo `updatedAt`).
- Ở dòng của từng môn: lấy buổi gần nhất của sinh viên trong môn đó.
- Ở tổng của nhóm: lấy buổi gần nhất của sinh viên trong tất cả các môn của nhóm.
- Khi có lọc ngày: chỉ xét các buổi học trong khoảng ngày đó.
- Mức trong buổi học được hệ thống cập nhật theo chỉ dẫn của giảng viên hoặc kết quả đánh giá thích ứng (code có sẵn trong `TutorSessionService`).

## 2. API (backend)

Tất cả dưới `/api/subject-groups`, cần đăng nhập với vai trò TEACHER, SENIOR_MENTOR hoặc ADMIN.

| Method | Đường dẫn | Việc làm |
|---|---|---|
| GET | `/api/subject-groups` | Danh sách nhóm môn |
| GET | `/api/subject-groups/{id}` | Chi tiết 1 nhóm môn |
| POST | `/api/subject-groups` | Tạo nhóm môn (trả 201) |
| PUT | `/api/subject-groups/{id}` | Sửa nhóm môn |
| DELETE | `/api/subject-groups/{id}` | Xóa nhóm môn |
| GET | `/api/subject-groups/statistics?from=&to=` | Thống kê tất cả nhóm môn |
| GET | `/api/subject-groups/{id}/statistics?from=&to=` | Thống kê 1 nhóm, có từng môn |

`from`, `to` có dạng `yyyy-MM-dd`, có thể bỏ trống.

Body khi tạo hoặc sửa:

```json
{
  "code": "LAP_TRINH",
  "name": "Nhóm môn lập trình",
  "description": "Các môn lập trình năm 1",
  "courseIds": ["PRF192", "PRO192"]
}
```

Kiểm tra dữ liệu (lỗi trả 400, không tìm thấy trả 404):

- `code`: bắt buộc, 2-40 ký tự (chữ, số, `_`, `-`), tự đổi sang chữ in hoa, khoảng trắng thành `_`, không được trùng.
- `name`: bắt buộc, tối đa 120 ký tự. `description`: tối đa 1000 ký tự.
- `courseIds`: ít nhất 1 môn, môn phải có trong bảng `courses`, môn trùng tự bỏ.
- Xóa nhóm môn chỉ xóa nhóm. Môn học, buổi học và dữ liệu sinh viên giữ nguyên.

Ví dụ kết quả thống kê 1 nhóm:

```json
{
  "groupId": "...", "code": "LAP_TRINH", "name": "Nhóm môn lập trình",
  "courseCount": 2, "totalSessions": 120, "completedSessions": 45,
  "learnerCount": 38, "enrolledCount": 60,
  "studentsByLevel": { "HIGH_SUPPORT": 10, "STANDARD": 20, "CHALLENGE": 6, "UNKNOWN": 2 },
  "lastSessionAt": "2026-12-10T21:15:00", "from": null, "to": null,
  "courses": [
    { "courseId": "PRF192", "courseName": "Programming Fundamentals",
      "totalSessions": 80, "completedSessions": 30, "learnerCount": 25, "enrolledCount": 35,
      "studentsByLevel": { "HIGH_SUPPORT": 8, "STANDARD": 12, "CHALLENGE": 4, "UNKNOWN": 1 },
      "lastSessionAt": "2026-12-10T21:15:00" }
  ]
}
```

## 3. Code đã viết

### Backend (`AI_Turtor_BE`)

| File | Mới / sửa | Nội dung |
|---|---|---|
| `entity/SubjectGroup.java` | Mới | Bảng MongoDB `subject_groups`: code (unique), name, description, courseIds, người tạo, người sửa, thời gian |
| `repository/SubjectGroupRepository.java` | Mới | `findByCode`, `findAllByOrderByCodeAsc` |
| `dto/SubjectGroupRequest.java` | Mới | Body của POST và PUT |
| `service/course/SubjectGroupService.java` | Mới | CRUD, kiểm tra dữ liệu, tính thống kê (1 lần đọc buổi học cho tất cả nhóm) |
| `controller/SubjectGroupController.java` | Mới | 7 API ở mục 2, đổi lỗi thành 400 / 404 |
| `config/SecurityConfig.java` | Sửa 1 dòng | `/api/subject-groups/**` cho TEACHER, SENIOR_MENTOR, ADMIN |
| `harness/repository/TutorSessionRepository.java` | Sửa | Thêm `findStatisticRowsByCourseIdIn`: chỉ đọc 6 trường cần cho thống kê |
| `repository/CourseEnrollmentRepository.java` | Sửa | Thêm `findByCourseIdIn` |
| `test/.../SubjectGroupServiceTest.java` | Mới | 6 test: tạo, trùng mã, môn không có, sửa, xóa, đếm lượt học và mức, lọc ngày |
| `test/.../SubjectGroupControllerTest.java` | Mới | 2 test: trả 201, 400, 404 |

### Frontend (`Ai_Turtor_FE/src`)

| File | Mới / sửa | Nội dung |
|---|---|---|
| `services/subjectGroupApi.js` | Mới | Gọi 7 API ở trên |
| `features/subject-groups/SubjectGroupsPage.jsx` | Mới | Trang dùng chung cho 3 vai trò: bảng nhóm môn, lọc ngày, nút thêm / sửa / xóa, form chọn môn, khung chi tiết theo từng môn |
| `app/routes.js` | Sửa | Thêm `/teacher/subject-groups`, `/senior/subject-groups`, `/admin/subject-groups` |
| `config/navigation.js` | Sửa | Thêm mục menu "Thống kê nhóm môn" cho Teacher, Senior, Admin |
| `app/workspaces/TeacherWorkspace.jsx`, `SeniorWorkspace.jsx`, `AdminWorkspace.jsx` | Sửa | Gắn trang vào từng không gian làm việc |

## 4. Cách dùng trên web

1. Đăng nhập bằng tài khoản Teacher, Senior Mentor hoặc Admin.
2. Mở menu **Thống kê nhóm môn**.
3. Bấm **Thêm nhóm môn**, nhập mã, tên, chọn các môn, bấm **Tạo**.
4. Bảng hiện lượt học, người học / ghi danh, số học sinh ở từng mức.
5. Chọn **Từ ngày**, **Đến ngày** để lọc theo thời gian.
6. Nút biểu đồ: xem chi tiết từng môn. Nút bút: sửa. Nút thùng rác: xóa (có hỏi lại).

## 5. Đã kiểm tra

- Backend: 8 test mới đều đạt. Chạy toàn bộ 797 test: 2 test lỗi không liên quan đến thay đổi này:
  - `GuidedPracticeAndVoiceTest.keepsTheBlankWhenOnlyItsHintQuotesTheAnswer` cũng lỗi trên main chưa sửa.
  - `ChapterTitleLocalizerTest.namesFromAnOlderStyleAreWrittenAgain` đạt khi chạy riêng, chỉ lỗi khi chạy chung (phụ thuộc thứ tự test).
- Frontend: `eslint` sạch, 230 contract test và 262 unit test đạt, `vite build` thành công.
- Chưa chạy thử toàn bộ app (backend + MongoDB + web) với dữ liệu thật.

## 6. Lưu ý

- Teacher thấy thống kê dạng **số đếm** của cả nhóm môn, không thấy danh sách tên sinh viên.
- Teacher cũng sửa và xóa được nhóm môn do người khác tạo (theo yêu cầu "CRUD đầy đủ"). Nếu cần giới hạn, có thể thêm kiểm tra `createdBy` trong `SubjectGroupService.update` và `delete`.
- Nhóm môn được lưu trong bảng mới `subject_groups`, không cần migration cho dữ liệu cũ.
