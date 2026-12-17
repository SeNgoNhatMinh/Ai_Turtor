# Đăng nhập Google cho sinh viên

Không cần Firebase. Project dùng Google Identity Services để lấy **ID token** ở trình duyệt; backend xác minh token với khóa công khai của Google rồi cấp JWT và refresh cookie hiện có.

## Cấu hình

1. Trong Google Cloud Console, cấu hình màn hình đồng ý/branding, rồi tạo **OAuth 2.0 Client ID** loại **Web application**. Thêm các JavaScript origins dùng thực tế: `http://localhost:5173` và `https://ai-tutur-platform.up.railway.app` (nếu đây vẫn là domain deploy). Nếu ứng dụng còn ở chế độ Testing, thêm tài khoản Google dùng thử vào danh sách test users. Callback popup của Google Identity Services không cần redirect URI.
2. Đặt cùng một Web client ID vào `GOOGLE_CLIENT_ID` của backend và `VITE_GOOGLE_CLIENT_ID` của frontend. Client ID là định danh công khai; **không** đặt client secret ở frontend.
3. Với Docker Compose, đặt hai biến trong `.env.deploy` rồi rebuild cả API và frontend. Với Vite chạy local, đặt `VITE_GOOGLE_CLIENT_ID` trong `Ai_Turtor_FE/.env` rồi khởi động lại Vite. Với Railway, đặt `GOOGLE_CLIENT_ID` ở service backend và `VITE_GOOGLE_CLIENT_ID` ở **build environment** của frontend rồi redeploy cả hai.
4. Truy cập trang đăng nhập và thử bằng một Google account đã xác minh email. Nếu chưa cấu hình client ID, giao diện hiện thông báo thay cho nút không hoạt động.

## Quy tắc tài khoản

- Google `sub` là định danh đăng nhập ổn định và được lưu trong `users.googleSubject` với chỉ mục duy nhất.
- Tài khoản Google mới được tạo với vai trò `STUDENT`; việc đăng ký lớp học vẫn theo luồng hiện có.
- Sinh viên đã có tài khoản mật khẩu được ghép theo email chỉ khi email Gmail hoặc Google Workspace có `hd` khớp domain email. Mật khẩu và tiến độ học cũ được giữ nguyên.
- Tài khoản giảng viên, senior, admin và email bên thứ ba chưa ghép không được tự động nhận quyền qua email. Cần đăng nhập bằng phương thức hiện tại cho các trường hợp này.
- Backend từ chối token không hợp lệ, hết hạn, sai audience/issuer hoặc email chưa xác minh.

## Kiểm thử nhanh

- Đăng nhập Google trên FE; kiểm tra `/api/users/google` trả `200`, `token`, `userId`, `role: STUDENT` và cookie `ai_tutor_refresh` HttpOnly.
- F5 trang và kiểm tra phiên vẫn được phục hồi qua `/api/users/refresh`.
- Thử tài khoản sinh viên đã có với cùng Google email; `userId` và tiến độ học phải giữ nguyên.
- Thử token sai hoặc tài khoản admin/teacher; API phải từ chối.
