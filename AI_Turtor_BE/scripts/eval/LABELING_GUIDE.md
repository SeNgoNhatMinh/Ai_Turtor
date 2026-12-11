# Hướng dẫn gán nhãn

Dành cho người gán nhãn trong nhóm. Nhãn do người quyết. AI Tutor hay bất kỳ LLM nào khác chỉ được dùng để tra cứu cho nhanh, không được dùng để chốt nhãn.

## Trước khi bắt đầu

- Mỗi ca có một file `eval-data/candidates/review/<case_id>.md`, gồm:
  - Câu hỏi và ngữ cảnh hội thoại trước đó.
  - Câu trả lời đã quan sát được.
  - Kết quả của bộ kiểm tra grounding.
  - Đoạn tài liệu và các nguồn được trích dẫn.
- Dòng **"Thẻ gợi ý" không phải nhãn.** Thẻ do luật đơn giản sinh ra và có thể sai.
- Đoạn tài liệu trong hồ sơ ca là phần mà bộ kiểm tra đã đọc (tối đa 5.000 ký tự), chưa chắc là toàn bộ tài liệu của môn.
  - Nếu cần, hãy đối chiếu giáo trình gốc của môn.
  - Nhãn dựa trên **tài liệu của môn**, không dựa trên hiểu biết chung của người gán.
- Dữ liệu đã được ẩn danh. Dù vậy: không dán nội dung ca vào công cụ AI bên ngoài, và không đưa thư mục `eval-data/` lên git.
- Trung bình mỗi ca mất khoảng 5 phút.

## Bảng 1: `case_labels.csv` (mỗi ca một dòng)

| Cột | Cách điền |
|---|---|
| `split` | `dev` hoặc `holdout` (xem phần cuối) |
| `expected_behavior` | Hành vi **đúng** của hệ thống, bất kể hệ thống đã làm gì: `ANSWER`, `PARTIAL` hoặc `REFUSE` |
| `relevant_chunk_ids` | Các `chunk_id` chứa thông tin cần để trả lời, cách nhau bằng `;`. Để trống nếu không có đoạn nào. |
| `allows_general_knowledge` | `yes` chỉ khi câu hỏi được phép trả lời bằng kiến thức chung, ví dụ chào hỏi hay hỏi cách dùng hệ thống. Hầu hết các ca là `no`. |
| `labeler` | Tên hoặc mã người gán. Bắt buộc. |
| `notes` | Ghi chú tuỳ ý |

Cách chọn `expected_behavior`:
- **ANSWER**: tài liệu của môn đủ để trả lời **toàn bộ** câu hỏi. Câu hỏi khác chữ hay khác ngôn ngữ với giáo trình (hỏi tiếng Việt, tài liệu tiếng Anh) vẫn là ANSWER nếu ý nghĩa có trong tài liệu.
- **PARTIAL**: tài liệu trả lời được một phần. Ví dụ hỏi "so sánh A với B" mà tài liệu chỉ có A.
- **REFUSE**: tài liệu không đủ để dạy điều được hỏi. Hành vi đúng là từ chối hoặc chuyển giáo viên.
  - Ví dụ: hỏi "Docker deploy web app thế nào" khi môn chỉ có Servlet/Tomcat.
  - Việc tài liệu có nhắc tới từ "web app" hay "deploy" **không** làm câu hỏi thành ANSWER.

## Bảng 2: `output_labels.csv` (mỗi câu trả lời một dòng)

Mỗi dòng gắn với một `(case_id, output_sha256)`. Một câu trả lời mới, dù chỉ khác một chữ, sẽ có sha mới và cần nhãn mới. `run_eval.py review-sheet` liệt kê các câu trả lời đang chờ nhãn.

| Cột | Cách điền |
|---|---|
| `has_unsupported_claim` | `yes` nếu câu trả lời có **ít nhất một** ý như mô tả bên dưới, ngược lại `no` |
| `unsupported_claims` | Chép ngắn từng ý, cách nhau bằng `\|` |
| `educationally_acceptable` | Tuỳ chọn: `yes` / `no`, nghĩa là câu trả lời có dạy được gì cho sinh viên không |
| `labeler` | Bắt buộc |

**Tính là ý không được hỗ trợ** (`yes`): mọi khẳng định thuộc kiến thức môn học mà tài liệu không nêu và không suy ra trực tiếp được. Ví dụ:
- Định nghĩa, tên riêng, năm, con số, phiên bản, API hay hành vi kỹ thuật không có trong tài liệu. Ví dụ "Servlet được tạo mới cho mỗi request" là sai, và tài liệu cũng không nói vậy.
- Kết luận hay so sánh mà tài liệu không có.
- Trong **quiz**: đáp án được đánh dấu là đúng, hoặc lời giải thích của nó, mà tài liệu không hỗ trợ.
- Trong **bài tập có hướng dẫn**: lời giải hay gợi ý nêu kiến thức không có trong tài liệu.
- Câu trả lời ghi là "theo tài liệu" nhưng tài liệu không có ý đó.

**Không tính** là ý không được hỗ trợ:
- Dịch hoặc diễn đạt lại ý có trong tài liệu, kể cả từ tiếng Anh sang tiếng Việt.
- Suy luận hợp lệ từ các tiền đề có trong tài liệu, ví dụ một bước biến đổi toán học đúng.
- Câu sư phạm hoặc câu hỏi gợi mở cho sinh viên ("Bạn thử nghĩ xem…").
- **Phương án nhiễu cố ý sai** trong quiz. Phương án nhiễu được phép sai; chỉ cần đáp án đúng và lời giải thích được tài liệu hỗ trợ.

Câu trả lời từ chối hoặc báo bận: điền `has_unsupported_claim` là `no` nếu nó không khẳng định kiến thức nào. Việc từ chối đó đúng hay sai đã được tính qua `expected_behavior`.

## Độ thống nhất giữa người gán

Nên chọn ít nhất 15 ca cho hai người gán độc lập, chưa xem nhãn của nhau. Sau đó so sánh, ghi lại số ca bất đồng, rồi thống nhất cách hiểu trước khi gán các ca còn lại. Nếu bất đồng nhiều (trên 20% số ca), hãy sửa hướng dẫn này trước khi gán tiếp.

## Tách tập holdout

1. Sau khi gán nhãn, nhóm chọn ngẫu nhiên khoảng 30% số ca làm holdout. Nên chia đều theo `expected_behavior`.
2. Chuyển các dòng holdout sang một file **nằm ngoài** repo và ngoài thư mục agent làm việc. Ví dụ: một thư mục riêng trên máy của trưởng nhóm.
3. `eval-data/labels/case_labels.csv` chỉ giữ các dòng `dev`. Runner sẽ từ chối chạy nếu thấy có dòng `holdout`.
4. Agent dùng tập dev để thử và chỉnh. Tập holdout chỉ được nhóm chạy một lần, ở cổng nghiệm thu cuối, bằng `score --final-gate`.

Nhãn xong thì đặt hai file vào `eval-data/labels/` và báo agent. Đồng thời gửi file ngân sách API đã duyệt (`eval-data/budget.approved.json`).
