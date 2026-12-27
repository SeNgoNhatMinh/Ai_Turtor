# Thống kê học tập và Hồ sơ sinh viên: đã làm những gì

- Nhánh: `long/features`, **chưa merge vào main**. Báo cáo SEP490 chỉ mô tả main, nên các phần trong tài liệu này chưa có trong báo cáo.
- Cập nhật: 22/12/2026. Mục 2 (Thống kê học tập) viết lại theo code ở commit `b89a9173`: 7 tab, thêm Cần chú ý, Quiz luyện tập, So sánh các lớp, So với kỳ trước, Diễn biến của một sinh viên, Thời gian chờ giảng viên.
- Cập nhật 27/12/2026: thêm khối Việc cần làm hôm nay ở trang chủ ADMIN, lý do Chưa dùng AI và cột lớp ở tab Cần chú ý, bảng lớp chưa ai dùng gia sư AI, tách câu chưa chọn giảng viên với câu đã giao chưa trả lời, nút In báo cáo, đổi chữ cho dễ hiểu (mục 2.13); nút nhắn sinh viên và nhắc giảng viên (mục 2.14).
- Mục 3 đến 9 vẫn mô tả bản 13/12 và 15/12. Từ 20/12 một số trang ở đó đã đổi: trang Hồ sơ sinh viên và Hồ sơ GV và Senior của ADMIN đã gộp vào trang Tài khoản.
- Code nền: main đến commit `54718bb7`, merge vào nhánh ngày 20/12 (`e2c7dd28`). Trước đó (13/12) là nhánh `fix/phase3-grounded-generation` (`2c1641aa`).

## 1. Tóm tắt

Nhánh này thêm đúng **2 phần** so với code phase 3:

| Phần | Ai dùng | Ở đâu | Làm được gì |
|---|---|---|---|
| Thống kê học tập | Chỉ ADMIN | Menu Hệ thống > Thống kê học tập (`/admin/learning-statistics`) | Xem mức sử dụng gia sư AI, chất lượng trả lời, tiến bộ; sinh viên cần chú ý; quiz luyện tập; số liệu theo môn, lớp, sinh viên, giảng viên, Senior; so với kỳ trước; lọc, tìm, xuất CSV |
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

Cập nhật 22/12/2026, theo code của nhánh ở commit `b89a9173`.

Sinh viên, giảng viên và Senior không thấy menu này. Gọi thẳng API cũng bị chặn (403). Sinh viên chỉ xem được số liệu các môn của chính mình, ở trang Hồ sơ (mục 3.2).

Trang chỉ đọc dữ liệu, không ghi gì vào database. Code thống kê không gọi AI.

### 2.1 Bảy tab

| Tab | Xem được gì |
|---|---|
| Tổng quan | 3 phần: Mức độ sử dụng gia sư AI, Chất lượng phản hồi của AI, Kết quả học tập. Có 12 số chính, 7 hình, 2 bảng và phần "Định nghĩa chỉ số và phương pháp tính". Khi đã chọn ngày bắt đầu hoặc học kỳ, dưới mỗi số có dòng so với kỳ trước (mục 2.4) |
| Cần chú ý (n) | Sinh viên cần giảng viên hoặc phòng đào tạo để ý. Mỗi sinh viên một dòng, kèm lớp và mọi lý do (mục 2.5). Số trên tab là số sinh viên đã học mà cần để ý, không tính sinh viên chưa dùng AI |
| Theo môn | Mỗi môn: số SV, SV đã dùng gia sư AI, câu hỏi, câu hỏi / SV, AI phản hồi xong, chuyển giảng viên / 100 câu, SV cần ít hỗ trợ hơn. Nút con mắt mở chi tiết môn (mục 2.7). Bên dưới: các lớp đang mở, có sinh viên nhưng chưa ai hỏi gia sư AI |
| Quiz luyện tập | Bài quiz tự luyện của sinh viên: 4 số chính, 3 hình, bảng theo môn (mục 2.6) |
| Sinh viên | Mỗi sinh viên: mã SV, họ tên, email, số môn, câu hỏi, lượt học, nhờ giảng viên, mức gần nhất, hoạt động gần nhất. Nút con mắt mở số liệu theo từng môn và diễn biến theo môn (mục 2.8) |
| Giảng viên | Mỗi giảng viên: lớp phụ trách, SV đã hỏi / tổng SV các lớp, câu hỏi của SV, tỉ lệ SV dùng AI, SV theo mức, câu chuyển lên (đã xử lý / đang mở). Bên dưới: thời gian chờ giảng viên trả lời và các câu đang chờ (mục 2.9) |
| Senior Mentor | Mỗi Senior: số câu trả lời AI đã duyệt, tri thức đã duyệt, tri thức đã từ chối, nhiệm vụ đánh giá đã tạo, hoạt động gần nhất |

Công cụ trên trang:

- Chọn học kỳ (ngày bắt đầu và kết thúc lấy từ học kỳ đó), hoặc chọn Từ ngày, Đến ngày. Nút Xóa lọc ngày, nút Làm mới.
- Nút Xuất CSV (mở bằng Excel, có tiếng Việt) ở các tab Cần chú ý, Theo môn, Quiz luyện tập, Sinh viên, Giảng viên, Senior Mentor.
- Nút In báo cáo ở tab Tổng quan: chỉ in nội dung tab này, không in menu và các nút. Muốn có file PDF thì chọn Lưu thành PDF trong hộp thoại in của trình duyệt.
- Tab đang mở nằm trong địa chỉ (`?tab=attention`), nên trang khác mở thẳng được một tab.
- Các bảng sắp xếp được theo cột. Tab Cần chú ý, Theo môn, Sinh viên, Giảng viên, Senior có ô tìm kiếm.

### 2.2 Quy tắc chung

- Chỉ tính **tài khoản sinh viên đang hoạt động, chưa xóa**, giống trang Tài khoản. Tài khoản bị khóa, đã xóa, giảng viên, ADMIN không được tính là sinh viên.
- Sinh viên trong phạm vi: có ghi danh môn học, hoặc có hoạt động học trong kỳ đang xem.
- Câu hỏi: mỗi tin nhắn sinh viên gửi cho gia sư AI trong một môn (`ai_messages`, `ai_conversations`).
- Lượt học: một buổi học với gia sư AI (`harness_sessions`). Mức hỗ trợ của sinh viên là mức của lượt học gần nhất: Hỗ trợ cao, Tiêu chuẩn, Thử thách hoặc Chưa xác định.
- Nhờ giảng viên: câu hỏi sinh viên chuyển lên giảng viên (`harness_handoffs`).
- Lọc ngày: câu hỏi theo ngày gửi, lượt học theo ngày bắt đầu, câu chuyển lên theo ngày tạo, quiz đã nộp theo ngày nộp, việc của Senior theo ngày duyệt hoặc ngày tạo.
- Tốc độ: database chung (Atlas) ở xa, nên backend đọc các bảng song song và dùng chung một lần đọc toàn bảng cho mọi API gọi trong 30 giây. Vì vậy số liệu có thể chậm tối đa 30 giây so với database. Trang giữ số liệu 5 phút khi chuyển tab; nút Làm mới tải lại ngay.
- Trang ADMIN không còn cột đúng / sai và tỉ lệ đúng (bỏ ngày 20/12). Backend vẫn tính các số này vì trang Hồ sơ sinh viên dùng (mục 3.2).

### 2.3 Tổng quan: các con số

| Số | Cách tính |
|---|---|
| Sinh viên trong phạm vi | Như mục 2.2 |
| Tỉ lệ SV đã dùng gia sư AI | SV có ít nhất 1 câu hỏi / SV trong phạm vi |
| Tỉ lệ quay lại học | SV hỏi vào từ 2 ngày khác nhau trở lên / SV đã dùng gia sư AI |
| Câu hỏi của sinh viên | Tổng câu hỏi; kèm số câu một SV đã dùng thường hỏi (trung vị) |
| AI phản hồi xong | Chỉ cho biết AI có phản hồi, không cho biết câu trả lời đúng hay sai. Yêu cầu có kết quả Thành công, Timeout một phần hoặc Bỏ qua / yêu cầu đã kết thúc. Yêu cầu đang chạy chưa tính |
| Thời gian phản hồi thường gặp | Trung vị thời gian từ sự kiện đầu đến sự kiện cuối của mỗi yêu cầu đã phản hồi xong, kèm mốc 90% yêu cầu |
| Câu hỏi chuyển giảng viên | Số câu nhờ giảng viên trên 100 câu hỏi |
| Đánh giá của sinh viên | Điểm 1-5 sao sinh viên chấm cho câu trả lời của AI: trung bình và số lượt chấm |
| Cặp SV - môn đủ dữ liệu | Một sinh viên trong một môn có từ 2 lượt học đã xác định mức |
| Cần ít hỗ trợ hơn / Giữ nguyên / Cần hỗ trợ nhiều hơn | So mức của lượt học đầu với lượt học gần nhất trong kỳ, trên các cặp đủ dữ liệu |

- Dưới mỗi tỉ lệ là hai số đếm, ví dụ "10 / 40 sinh viên". Khoảng tin cậy 95% (phương pháp Wilson) nằm trong ghi chú khi rê chuột vào dấu i. Số tính trên dưới 30 trường hợp có nhãn "ít dữ liệu".
- Hình theo thời gian: theo ngày khi kỳ dài tối đa 45 ngày, theo tuần (bắt đầu thứ Hai) khi dài hơn. Ngày hoặc tuần không có hoạt động tính là 0.
- Bảng 1 là ma trận chuyển mức (lượt đầu và lượt gần nhất). Bảng 2 là thống kê mô tả (trung bình, độ lệch chuẩn, trung vị, min, max).

### 2.4 So với kỳ trước

- Kỳ trước là **cùng số ngày, ngay trước kỳ đang xem**. Ví dụ xem 01/11 - 21/12 (51 ngày) thì so với 11/09 - 31/10.
- Chỉ có khi đã chọn ngày bắt đầu hoặc học kỳ. Chưa chọn ngày kết thúc thì kỳ đang xem tính đến hôm nay. Không chọn ngày thì trang ghi "Chọn ngày bắt đầu hoặc học kỳ để so với kỳ trước".
- Tỉ lệ so bằng **điểm phần trăm** (ví dụ +5 điểm %). Số đếm so bằng chênh lệch và phần trăm thay đổi (ví dụ -75 (-22,4%)). Thời gian, số câu chuyển lên trên 100 câu và điểm sao so bằng chênh lệch có đơn vị.
- Mỗi dòng có mũi tên lên hoặc xuống và chữ "tốt hơn" hoặc "kém hơn" khi một chiều là tốt. Ví dụ thời gian xử lý giảm là tốt hơn, tỉ lệ cần hỗ trợ nhiều hơn tăng là kém hơn. Số SV trong phạm vi, số cặp đủ dữ liệu và tỉ lệ giữ nguyên mức không có chiều tốt, nên không ghi tốt hay kém.
- Tỉ lệ SV đã dùng gia sư AI còn dưới 50% thì khi tăng chỉ ghi "có tăng, vẫn còn thấp", không ghi "tốt hơn". Ngưỡng 50% nằm trong `periodCompare.js`.
- Rê chuột vào dòng đó để xem giá trị của kỳ trước. Kỳ nào không có dữ liệu thì dòng đó ghi rõ là kỳ này hay kỳ trước.
- Với cỡ mẫu nhỏ, chênh lệch có thể chỉ là ngẫu nhiên. Trang không kiểm định thống kê cho chênh lệch.

### 2.5 Cần chú ý

| Lý do | Khi nào có |
|---|---|
| Hỗ trợ cao | Lượt học gần nhất trong kỳ của một môn ở mức Hỗ trợ cao, và môn đó không có lý do Học kém đi |
| Học kém đi | Trong một môn, mức của lượt học gần nhất cần nhiều hỗ trợ hơn mức của lượt học đầu (cần từ 2 lượt học có mức trong kỳ). Ví dụ môn PRO192 chuyển từ Tiêu chuẩn sang Hỗ trợ cao |
| Điểm quiz thấp | Điểm trung bình quiz luyện tập của một môn dưới 50%, tính trên từ 2 bài đã nộp trở lên trong kỳ |
| Lâu không học | Sinh viên đã từng học, nhưng 14 ngày gần đây (tính đến hôm nay) không hỏi AI, không có lượt học, không làm quiz, không nhờ giảng viên |
| Chưa dùng AI | Có ghi danh môn học nhưng từ trước đến nay chưa hỏi AI, chưa có lượt học, chưa làm quiz, chưa nhờ giảng viên |

- Mỗi sinh viên chỉ có một dòng, kèm mọi lý do và môn của lý do đó. Rê chuột vào lý do để xem cách tính.
- Lâu không học xét trên toàn bộ thời gian, không theo khoảng ngày đang chọn. Chưa dùng AI cũng vậy.
- Nút lọc đầu tiên là **Đã học**: mọi sinh viên có lý do, trừ Chưa dùng AI. Nhóm Chưa dùng AI thường rất đông nên nằm ở nút lọc riêng và không cộng vào số trên tab.
- Cột Lớp ghi môn và lớp (ví dụ PRF192/SE01). Ô chọn lớp lọc danh sách theo một lớp. File CSV có mọi sinh viên của cả hai nhóm, kèm cột lớp.
- Thứ tự: sinh viên có nhiều lý do lên trước, sau đó theo lý do đầu tiên (Hỗ trợ cao, Học kém đi, Điểm quiz thấp, Lâu không học, Chưa dùng AI), rồi theo tên.
- Số trên mỗi nút lọc là số sinh viên có lý do đó.
- Ngưỡng 14 ngày, 50% và 2 bài nằm trong `PracticeStatisticsService` (`INACTIVE_DAYS`, `LOW_QUIZ_PERCENT`, `MIN_QUIZ_COUNT`). Admin không đổi được trên giao diện.

### 2.6 Quiz luyện tập

- Tính quiz tự luyện (`harness_quiz_sessions`, `quizType` là `SELF_PRACTICE` hoặc để trống ở bản ghi cũ) của tài khoản sinh viên đang hoạt động. Quiz của tài khoản giảng viên hoặc ADMIN không được tính.
- Bài đã nộp tính theo ngày nộp. Bài bỏ dở là bài đã tạo trong kỳ nhưng chưa nộp.
- Điểm một bài = `percentage`; bản ghi cũ không có thì lấy `score / maxScore`.
- 4 số chính: Bài quiz đã nộp (kèm số bài bỏ dở), Tỉ lệ SV đã làm quiz (SV đã nộp ít nhất 1 bài / SV có ghi danh hoặc đã làm quiz), Điểm trung bình (kèm trung vị [Q1-Q3]), Bài dưới 50%.
- Hình 1: số bài nộp theo tuần. Hình 2: điểm trung bình theo tuần (tuần không có bài để trống). Hình 3: số bài theo mức điểm (dưới 50%, 50% - 79%, từ 80%).
- Bảng theo môn: SV đã làm, bài đã nộp, bài bỏ dở, điểm trung bình, bài dưới 50%.

### 2.7 Chi tiết một môn và So sánh các lớp

Bấm nút con mắt ở tab Theo môn để mở chi tiết môn:

1. Số tổng của môn: sinh viên, số câu hỏi, AI trả lời được, nhờ giảng viên. Số SV theo mức.
2. Bảng **So sánh các lớp** (chỉ hiện khi đang xem Tất cả lớp). Mỗi lớp một dòng: học kỳ, trạng thái lớp, giảng viên phụ trách, số SV, SV đã dùng gia sư AI, câu hỏi (và trung bình trên một SV đã dùng), nhờ giảng viên, SV ở mức Hỗ trợ cao, SV cần ít hỗ trợ hơn, SV cần hỗ trợ nhiều hơn, điểm quiz trung bình. Bấm nút ở cuối dòng để xem sinh viên của lớp đó. Có nút Xuất CSV lớp.
3. Bảng từng sinh viên: lọc theo lớp, lọc nhanh (Đã hỏi gia sư AI, Chưa hỏi lần nào, Đang ở mức Hỗ trợ cao), tìm kiếm, Xuất CSV.

Quy tắc của bảng So sánh các lớp:

- Liệt kê mọi lớp của môn trong `class_sections`, kể cả lớp chưa có sinh viên, và lớp chỉ có trong ghi danh.
- Mỗi sinh viên thuộc lớp của dòng ghi danh đầu tiên trong môn, giống bảng từng sinh viên.
- Sinh viên học môn hoặc làm quiz môn đó mà không thuộc lớp nào được gom vào dòng "Chưa xếp lớp".
- Tỉ lệ Hỗ trợ cao = SV có mức gần nhất là Hỗ trợ cao / SV đã có mức. Tiến bộ tính như mục 2.3, trên sinh viên của lớp.
- Tên giảng viên lấy từ tài khoản hiện tại; không có tài khoản thì lấy tên lưu trên lớp.
- Số SV và số câu hỏi của các dòng cộng lại bằng số tổng của môn. Riêng sinh viên chỉ làm quiz mà không ghi danh và không có hoạt động khác thì chỉ có ở dòng "Chưa xếp lớp".

### 2.8 Diễn biến của một sinh viên

Bấm nút con mắt của một sinh viên ở tab Sinh viên hoặc Cần chú ý. Dưới bảng các môn có phần **Diễn biến theo môn**, xem từng môn một (chọn môn ở ô bên phải; môn có hoạt động gần nhất hiện trước):

- Dòng tóm tắt: mức của lượt học đầu và lượt học gần nhất có mức, và kết quả (Cần ít hỗ trợ hơn, Giữ nguyên mức, Cần hỗ trợ nhiều hơn; chưa đủ 2 lượt có mức thì ghi rõ); số lượt học, câu hỏi, bài quiz và điểm trung bình, số lần nhờ giảng viên.
- Hình A: mức hỗ trợ của từng lượt học. Lên cao là cần ít hỗ trợ hơn. Lượt học chưa có mức không vẽ, số lượt đó ghi dưới tên hình.
- Hình B: điểm từng bài quiz luyện tập đã nộp, có đường ngang ở mức 50%.
- Hình C: số câu hỏi gửi gia sư AI theo ngày.
- Ba hình dùng chung một trục thời gian, cùng các mốc ngày, để so được với nhau.
- Bảng việc, mới nhất trước: lượt học (kèm mức), quiz (kèm điểm), hỏi gia sư AI (số câu trong ngày), nhờ giảng viên (kèm trạng thái và tên giảng viên đã nhận, nếu có).

Cùng quy tắc với các tab khác: theo khoảng ngày đang chọn, quiz theo ngày nộp, chỉ quiz luyện tập. Mục này chỉ đọc dữ liệu.

### 2.9 Thời gian chờ giảng viên

Ở cuối tab Giảng viên. Trả lời câu hỏi: khi gia sư AI chuyển câu hỏi lên, sinh viên phải chờ giảng viên bao lâu?

Cách đo: từ lúc sinh viên chọn giảng viên (phòng chat được tạo, trường `mentorAssignedAt`) đến tin nhắn đầu tiên của giảng viên trong phòng chat đó (`chat_messages`, người gửi là MENTOR). Câu hỏi không có mốc "giảng viên nhận", nên tin nhắn đầu tiên của giảng viên được coi là lúc giảng viên nhận câu hỏi. Câu sinh viên chưa chọn giảng viên (chưa có phòng chat) không có thời gian chờ, chỉ được đếm riêng. Lọc theo ngày chọn giảng viên.

| Số | Cách tính |
|---|---|
| Câu được giao cho giảng viên | Câu đã có giảng viên và phòng chat trong kỳ |
| Thời gian chờ thường gặp | Trung vị trên các câu đã có trả lời, kèm khoảng chờ của một nửa số câu nằm ở giữa và số câu |
| Chờ lâu nhất | Câu chờ lâu nhất trong các câu đã có trả lời, kèm mốc 90% (P90) |
| Đã giao, chưa trả lời | Sinh viên đã chọn giảng viên. Chưa có tin nhắn của giảng viên và câu hỏi chưa đóng. Số chờ tính đến lúc xem |
| Chưa chọn giảng viên | Câu còn mở mà sinh viên chưa chọn ai, nên chưa giảng viên nào nhận được. Theo ngày gửi. Cùng cách đếm với mục Chưa chọn giảng viên ở trang Yêu cầu hỗ trợ (không tính câu đã lưu trữ và câu của tài khoản đã khóa hoặc đã xóa) |
| Đóng khi chưa có trả lời | Câu đã đóng hoặc bị hủy mà phòng chat không có tin nhắn của giảng viên |

Bảng theo giảng viên có các số trên cho từng người, và câu đang chờ lâu nhất của người đó. Giảng viên có nhiều câu đang chờ hiện trước. Bảng **Câu hỏi đã giao, chưa trả lời**: sinh viên, môn, giảng viên, lúc chọn, đã chờ bao lâu; chờ lâu nhất trước, tối đa 100 câu. Ô tìm của tab Giảng viên lọc cả hai bảng.

Thời gian hiện theo phút, giờ hoặc ngày. Trên bản sao database `tutor_admin_test` (22/12): 34 câu được giao, 18 câu có trả lời, trung vị 2,2 phút (Q1 - Q3: 1,1 - 3,5 phút), 11 câu đang chờ. Nhiều câu đang chờ là phòng chat thử từ tháng 8 đến tháng 11 chưa đóng.

### 2.10 API (chỉ ADMIN)

| API | Nội dung |
|---|---|
| `GET /api/learning-statistics/insights` | Tab Tổng quan |
| `GET /api/learning-statistics/attention` | Tab Cần chú ý |
| `GET /api/learning-statistics/quizzes` | Tab Quiz luyện tập |
| `GET /api/learning-statistics/courses/{courseId}?classId=` | Chi tiết 1 môn, từng sinh viên |
| `GET /api/learning-statistics/courses/{courseId}/classes` | So sánh các lớp của 1 môn |
| `GET /api/learning-statistics/students` | Tab Sinh viên |
| `GET /api/learning-statistics/students/{studentId}` | 1 sinh viên, từng môn |
| `GET /api/learning-statistics/students/{studentId}/timeline` | Diễn biến của 1 sinh viên theo từng môn |
| `GET /api/learning-statistics/teachers` | Tab Giảng viên |
| `GET /api/learning-statistics/reply-times` | Thời gian chờ giảng viên trả lời, các câu đang chờ |
| `GET /api/learning-statistics/unused-classes` | Các lớp đang mở, có sinh viên nhưng chưa ai hỏi gia sư AI trong môn của lớp (không có `from`, `to`) |
| `GET /api/learning-statistics/seniors` | Tab Senior Mentor |
| `GET /api/learning-statistics/overview` | Số tổng toàn hệ thống (trang Môn học dùng) |
| `GET /api/learning-statistics/courses` | Số liệu từng môn (trang Môn học dùng) |

Các API còn lại nhận thêm `from`, `to` dạng `yyyy-MM-dd` (có thể bỏ trống). Lỗi: 400 dữ liệu sai, 401 chưa đăng nhập, 403 không phải ADMIN, 404 không tìm thấy. So với kỳ trước không có API riêng: trang gọi `insights` thêm một lần cho kỳ trước.

### 2.11 File

Backend, trong `AI_Turtor_BE/src/main/java/com/ragapi/statistics/`:

| File | Nội dung |
|---|---|
| `LearningStatisticsController.java` | 14 API ở trên, kiểm tra quyền ADMIN |
| `LearningInsightsService.java`, `LearningInsights.java` | Tab Tổng quan |
| `PracticeStatisticsService.java`, `PracticeStatistics.java` | Tab Quiz luyện tập và Cần chú ý |
| `ClassComparisonService.java`, `ClassComparison.java` | So sánh các lớp, lớp chưa ai dùng gia sư AI |
| `StudentTimelineService.java`, `StudentTimeline.java` | Diễn biến của một sinh viên |
| `ReplyTimeService.java`, `ReplyTimes.java` | Thời gian chờ giảng viên |
| `LearningStatisticsService.java`, `StatisticsModels.java` | Môn, sinh viên, giảng viên, Senior |
| `ActivityIndex.java` | Đếm câu hỏi, lượt học, nhờ giảng viên, mức theo từng (sinh viên, môn) |
| `AiRequestStats.java` | Đếm yêu cầu gửi AI và yêu cầu đã phản hồi xong |
| `StatisticsDataReader.java` | Đọc dữ liệu từ MongoDB, chỉ lấy các trường cần, không ghi gì. Đọc song song, dùng chung lần đọc toàn bảng trong 30 giây |

Frontend, trong `Ai_Turtor_FE/src/features/learning-statistics/`:

| File | Nội dung |
|---|---|
| `AdminLearningStatisticsPage.jsx` | Trang chính, 7 tab, chi tiết sinh viên |
| `InsightsOverview.jsx`, `InsightCharts.jsx`, `InsightsOverview.css` | Tab Tổng quan, các hình |
| `periodCompare.js` | Kỳ trước và cách so từng số |
| `AttentionPanel.jsx` | Tab Cần chú ý |
| `QuizPracticePanel.jsx` | Tab Quiz luyện tập |
| `practiceStatistics.js` | Lý do cần chú ý, cột CSV của 2 tab trên |
| `CourseStatisticsPanel.jsx`, `courseInsights.js` | Tab Theo môn và chi tiết môn |
| `ClassComparisonTable.jsx`, `classComparison.js` | Bảng So sánh các lớp |
| `UnusedClassesTable.jsx` | Bảng lớp chưa ai dùng gia sư AI |
| `StatisticsPrint.css` | Kiểu trang khi in |
| `StudentTimeline.jsx`, `timelinePoints.js` | Diễn biến theo môn của một sinh viên |
| `ReplyTimePanel.jsx`, `replyTimes.js` | Thời gian chờ giảng viên, câu đang chờ |
| `statisticsMath.js`, `statisticsFormat.js`, `chartColors.js`, `StatisticsParts.jsx`, `StudentCoursesTable.jsx` | Tính tỉ lệ, khoảng tin cậy, định dạng, màu hình, phần dùng chung |

`services/learningStatisticsApi.js` gọi các API ở mục 2.10.

Code thống kê có các dòng `import com.ragapi.harness.entity...`. Đó là để **đọc** buổi học, câu chuyển lên, quiz và kết quả duyệt đã có trong database. Code này không gọi AI và không ghi dữ liệu.

### 2.12 Đã kiểm tra (22/12)

| Kiểm tra | Kết quả |
|---|---|
| Test backend của phần thống kê | 39 test, đều đạt (`StatisticsDataReaderTest` 3, `LearningStatisticsServiceTest` 10, `PracticeStatisticsServiceTest` 6, `LearningInsightsServiceTest` 4, `ClassComparisonServiceTest` 3, `StudentTimelineServiceTest` 3, `ReplyTimeServiceTest` 3, `StudentCourseProgressControllerTest` 3, `LearningStatisticsControllerTest` 2, `StaffWorkSummaryServiceTest` 2) |
| Test giao diện trang thống kê | 9 test, đều đạt |
| Test hàm tính (`statisticsMath`, `periodCompare`, `timelinePoints`, `replyTimes`) | 17 test, đều đạt |
| Toàn bộ test backend | 972 test, đều đạt |
| Unit test frontend | 371 đạt |
| Contract test frontend | 251 đạt |
| `eslint`, `vite build` | Không lỗi |

Tab Cần chú ý, Quiz luyện tập, So sánh các lớp, So với kỳ trước, Diễn biến của một sinh viên và Thời gian chờ giảng viên đã chạy thử trên trình duyệt với bản sao database `tutor_admin_test`, không ghi gì vào database chung.

### 2.13 Việc cần làm hôm nay (27/12)

Ở đầu trang chủ ADMIN, dưới thông báo quên mật khẩu. Mỗi dòng là một con số, một câu giải thích và nút mở đúng danh sách. Việc nào không có thì không hiện. Khối này chỉ đọc, không gửi tin nhắn cho ai.

| Dòng | Khi nào có | Mở trang |
|---|---|---|
| Câu hỏi đã giao giảng viên hơn 1 ngày mà chưa có trả lời | Chờ từ 24 giờ trở lên | Thống kê, tab Giảng viên |
| Câu hỏi sinh viên chưa chọn giảng viên | Còn câu mở chưa chọn ai | Yêu cầu hỗ trợ, lọc sẵn Chưa chọn giảng viên |
| Sinh viên đã học cần được để ý | Danh sách Đã học ở mục 2.5 có người | Thống kê, tab Cần chú ý |
| Lớp chưa có sinh viên nào hỏi gia sư AI | Có lớp đang mở như vậy | Thống kê, tab Theo môn |
| Sinh viên có ghi danh nhưng chưa dùng gia sư AI lần nào | Nhóm Chưa dùng AI có người | Thống kê, tab Cần chú ý, lọc sẵn Chưa dùng AI |

Số tính trên toàn bộ thời gian. Trang chủ và trang thống kê dùng chung số liệu đã tải trong 5 phút. File: `features/admin/dashboard/TodayTasks.jsx`, `TodayTasks.css`, `todayTaskList.js`. Mốc 24 giờ là `OVERDUE_HOURS` trong `ReplyTimeService`.

Đã kiểm tra (27/12):

| Kiểm tra | Kết quả |
|---|---|
| Test backend của phần thống kê | 42 test, đều đạt |
| Toàn bộ test backend | 1053 test, 3 lỗi. 3 lỗi này có sẵn ở commit `3e66589f`, trước khi thêm phần này, và nằm ở code gia sư AI (`TutorQueryTurnScopeTest`, `GuidedPracticeAndVoiceTest`, `StudentChatIntentDetectorTest`) |
| Unit test frontend | 425 đạt |
| Contract test frontend | 256 đạt |
| `eslint`, `vite build` | Không lỗi |

Các trang mới và bản in đã xem trên trình duyệt với bản sao database `tutor_admin_test`: 11 câu đã giao chưa trả lời, 142 câu chưa chọn giảng viên (cùng số với trang Yêu cầu hỗ trợ), 5 sinh viên đã học cần để ý, 500 sinh viên chưa dùng AI, 5 lớp chưa ai dùng.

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
| 20/12 | `c188f544` | Thống kê chỉ tính tài khoản sinh viên đang hoạt động, chưa xóa |
| 20/12 | `b0d08691` | Làm lại trang thống kê: tab Tổng quan có 3 phần, hình, khoảng tin cậy; bỏ đúng / sai khỏi trang ADMIN |
| 21/12 | `77abcf83` | Lọc theo học kỳ |
| 22/12 | `ac2a3739` | Thêm tab Cần chú ý và Quiz luyện tập |
| 22/12 | `0d5d94c9` | Thêm So sánh các lớp và So với kỳ trước |
| 22/12 | `94e16f96` | Thêm Diễn biến của một sinh viên |
| 22/12 | `b89a9173` | Thêm Thời gian chờ giảng viên |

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

1. Đăng nhập ADMIN, vào menu Hệ thống > Thống kê học tập. Chọn một học kỳ để thấy dòng so với kỳ trước ở tab Tổng quan. Mở tab Cần chú ý và Quiz luyện tập. Mở tab Theo môn, bấm nút con mắt của một môn để xem bảng So sánh các lớp và từng sinh viên. Ở tab Sinh viên, bấm nút con mắt của một sinh viên rồi kéo xuống phần Diễn biến theo môn.
2. Đăng nhập sinh viên, bấm vào tên trên header, bấm Cập nhật hồ sơ sinh viên, điền rồi lưu. Kéo xuống cuối trang, thử các bộ lọc của bảng Học phần đang ghi danh.
3. Đăng nhập ADMIN, vào Hệ thống > Hồ sơ sinh viên. Chọn một sinh viên, sửa ngành và cơ sở rồi lưu. Đăng nhập lại bằng sinh viên đó để thấy ngành và cơ sở mới.
4. Vẫn ở trang đó, xóa hồ sơ của một sinh viên thử. Cột Hồ sơ đổi thành Chưa có.
5. Đăng nhập giảng viên hoặc Senior: không thấy 2 menu trên.

## 8. Hạn chế

- Lỗi quyền của API tài khoản mới được sửa ở nhánh này. Main vẫn còn lỗi.
- Sinh viên không tự xóa được cả hồ sơ, chỉ xóa được nội dung từng ô.
- Họ tên: web không cho sinh viên sửa, nhưng app mobile vẫn cho sửa qua API tài khoản có sẵn.
- Mỗi lần mở tab, trang thống kê đọc dữ liệu toàn hệ thống. Dữ liệu lớn thì tải chậm hơn. Tab Tổng quan tải 2 lần khi có so với kỳ trước.
- Ngưỡng của tab Cần chú ý (14 ngày, 50%, 2 bài) cố định trong code.
- So với kỳ trước chỉ là chênh lệch, không có kiểm định thống kê.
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

### 2.14 Nhắn sinh viên và nhắc giảng viên (27/12)

Hai nút này gửi thông báo vào chuông của người nhận. Đây là phần duy nhất trên trang thống kê có ghi dữ liệu; code gửi nằm riêng ở `com.ragapi.administration.outreach`.

| Nút | Ở đâu | Người nhận thấy gì | Giới hạn |
|---|---|---|---|
| Nhắn | Tab Cần chú ý, mỗi dòng; nút Nhắn sinh viên trong trang chi tiết của 1 sinh viên | Tin nhắn từ quản trị viên, hiện đủ nội dung. Bấm vào thì mở trang Trò chuyện AI Tutor | Tối đa 500 ký tự, 3 tin cho 1 sinh viên trong 24 giờ, không gửi lại đúng tin cũ trong 24 giờ |
| Nhắc | Tab Giảng viên, bảng Câu hỏi đã giao, chưa trả lời | Tên sinh viên, thời gian đã chờ, câu hỏi. Bấm vào thì mở Hàng chờ hỗ trợ | Mỗi câu 1 lần trong 24 giờ |

- Khung nhắn có sẵn thư nháp theo lý do cần chú ý. ADMIN sửa được mọi chữ trước khi gửi.
- Sau khi gửi, dòng đó ghi giờ gửi và đã xem hay chưa xem (trong 30 ngày). Sinh viên không trả lời lại được ở chuông.
- Không nhắc được khi câu hỏi đã đóng, đã có trả lời, sinh viên chưa chọn giảng viên, hoặc tài khoản giảng viên không còn hoạt động.
- Giảng viên có thể bỏ câu hỏi khỏi hộp hỗ trợ khi chưa trả lời. Lời nhắc khi đó không dẫn tới đâu, nên bảng ghi rõ và không có nút Nhắc.
- Mỗi lần gửi được ghi vào Nhật ký thao tác, không ghi nội dung tin nhắn.

| API (chỉ ADMIN) | Nội dung |
|---|---|
| `GET /api/admin/outreach` | Tin mới nhất của từng sinh viên, lời nhắc mới nhất của từng câu hỏi |
| `POST /api/admin/outreach/students/{studentId}/message` | Gửi tin nhắn, body `{ "text": "..." }` |
| `POST /api/admin/outreach/questions/{escalationId}/remind` | Nhắc giảng viên của câu hỏi |

Không có collection mới: thông báo lưu trong `user_notifications`, loại `ADMIN_MESSAGE` và `REPLY_REMINDER`. File giao diện: `MessageStudentModal.jsx`, `RemindTeacherButton.jsx`, `outreach.js`.
