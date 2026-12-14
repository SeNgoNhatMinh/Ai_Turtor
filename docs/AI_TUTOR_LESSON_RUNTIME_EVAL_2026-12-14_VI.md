# AI Tutor – đối chiếu bài giảng với tài liệu và kiểm tra runtime (14/12/2026)

## Kết luận

**Chưa đạt điều kiện phát hành về chất lượng giảng dạy.** Backend và các dịch vụ local chạy được, nhưng bài học cùng một yêu cầu còn cho kết quả không ổn định; bộ kiểm tra LLM đã duyệt nhầm bài tập và câu quiz mơ hồ. Chốt chặn mới trả `INCOMPLETE` khi mọi lượt viết chỉ đọc nguồn bị cắt. Đây là cách tránh phát bài thiếu căn cứ, **chưa phải giải pháp chia section dài thành nhiều learning unit**.

Không commit/push, không reindex, không sửa MongoDB thật hoặc tiến độ sinh viên. Các lượt API sinh viên dùng tài khoản mới trên MongoDB tạm; các container tạm đã được dừng sau đánh giá.

## Phiên bản và cách kiểm tra

- Image backend đang chạy: `sha256:ec04c98cbae1ee476486ae95a2991a29f7accf46281c65191c7889eeff4fff0b`, build 14/12/2026 03:37:46 UTC. Compose map API host `8086` → container `8085`.
- FE `http://localhost:5173/`, API `http://localhost:8086/actuator/health`, Elasticsearch `http://localhost:9200/`, n8n `http://localhost:5678/healthz`: đều HTTP 200 sau khi dừng môi trường đánh giá.
- Môi trường đánh giá: API riêng `127.0.0.1:8087` + MongoDB tạm; cùng Elasticsearch hiện có. Chỉ copy một bản metadata CSD201 vào MongoDB tạm. Vì vậy thử nghiệm endpoint sinh viên có định tuyến/retrieval/generation/validation nhưng **không tái tạo đầy đủ outline và hồ sơ lớp trong MongoDB thật**, và không chứng minh luồng render FE bằng trình duyệt.
- Nguồn đóng băng CSD201 `3.2 Singly Linked Lists`: 12 chunk Elasticsearch, 11.206 ký tự nội dung; SHA-256 `F7CA7AABA000F3EC6F52C2E17FB3F951D2BF94936C8EFCB91BDAAA346EF43A96`. Giữ nguyên câu hỏi, phạm vi, ngôn ngữ và độ sâu trong `request.json`.

## Nguyên nhân đã xác nhận và thay đổi

| Mức | Bằng chứng / nguyên nhân | Sửa trong mã | Trạng thái |
| --- | --- | --- | --- |
| Cao | Worker CSD201 chỉ nhận 8.655/11.206 ký tự nguồn ở lần đầu vì prompt 32.327 ký tự bị fit xuống 15.000. Cắt từ cuối làm mất code và ngoại lệ. | Rút hướng dẫn worker lặp; ấn định `INCOMPLETE` khi mọi lượt writer chỉ thấy nguồn bị cắt. Có regression test. | Chặn bài thiếu nguồn; chưa chia section thành unit. |
| Cao | Validator loại ba phát biểu nền tảng nhưng vẫn phát bài; nhận verdict trước khi loại làm bằng chứng đủ sau khi loại. | Kiểm tra lại bài **còn sống** sau khi bỏ unit, một lần repair có giới hạn, thất bại trả `INCOMPLETE`. | Đã test; LLM vẫn có thể chấm sai ngữ nghĩa. |
| Cao | Quiz hỏi bước có điều kiện như thể luôn đúng; lượt thực tế sau sửa vẫn có câu `removeLast` vừa có đáp án O(n) nếu tự cài, vừa có đáp án “không được hỗ trợ” với lớp trong sách. | Prompt generator/verifier bắt nêu tiền điều kiện, xét từng lựa chọn và nhánh đặc biệt. | **Chưa giải quyết chắc chắn**; cần oracle đánh giá đáp án độc lập hoặc loại câu mơ hồ. |
| Cao | Bài tập `addLast` bỏ nhánh rỗng; một lượt sau đó yêu cầu `addFirst` khi rỗng nhưng bỏ cập nhật `tail`. | Worker bài tập đọc tới 6.000 thay vì 3.000 ký tự nguồn, giảm phần lesson lặp, yêu cầu điều kiện/nhánh; nếu thiếu bài tập đã kiểm tra thì trả `INCOMPLETE`. | Cải thiện một số lượt; vẫn có false approval. |
| Trung bình | Mã Java tự dựng trông như nguyên văn sách. | Gắn nhãn ví dụ bổ sung do AI tạo, không gắn citation giả cho code đó; citation ID lấy từ chunk. | Gắn nhãn được code fence; ví dụ tự dựng trong prose/bảng chưa phân loại hết. |
| Cao | Lộ trình cấp chương từ metadata tạm lẫn `Use as a Textbook`, `Exercises`, mục 7.1 và xếp 3.2 trước 3.1. | Chưa sửa theo một fixture chỉ có metadata của section 3.2; cần kiểm tra trên outline thật hoặc bản sao đầy đủ trước khi đổi thuật toán. | Release blocker cho phạm vi chương. |

Các thay đổi thuộc pipeline chung, không có quy tắc production nhắc tên sách, môn hoặc `Singly Linked Lists`.

## Đối chiếu bài CSD201 trước và sau

| Lượt | Nguồn thực vào writer | Kết quả | Đánh giá độc lập |
| --- | --- | --- | --- |
| Trước sửa, `response.json` | 8.655/11.206 ký tự; verifier có passage writer chưa đọc | Phát bài, không có guided practice; 0 citation do seam cũ thiếu metadata | Thiếu định nghĩa `next`; quiz `tail.next` không giới hạn danh sách không rỗng; code tự dựng không nhãn. **Không đạt**. |
| Sau sửa trung gian, `response-final2.json` | 9.416/11.208 ký tự context; vẫn bị cắt 1.792 ký tự | `PARTIAL`, 6 citation entries, bài tập có hướng dẫn | Bài tập `addLast` nói rõ không rỗng và 3 quiz có đáp án duy nhất; phần giải thích lại thiếu định nghĩa rõ `element/next`, ví dụ chỉ nêu thao tác. **Chưa đạt đầy đủ**. |
| Lặp cùng request, `response-repeat.json` | Cùng ngân sách 9.416/11.208 | `PARTIAL` | Có `element/next`, nhưng `removeFirst` pseudocode không kết thúc nhánh rỗng; bài tập `addFirst` hỏi trường hợp rỗng mà thiếu cập nhật `tail`. **Không đạt** dù verifier đã duyệt. |
| Image cuối, `response-release-csd.json` | Writer vẫn nhận nguồn bị cắt; check mới bắt điều này | `INCOMPLETE` sau 3.680 ms; không phát bài | Fail closed đúng kỳ vọng. Chưa có bài hoàn chỉnh cho section 11.206 ký tự. |

Số `11.208` là context có ký tự phân tách, còn `11.206` là nội dung nguồn. Trong lượt trung gian, 6 citation ID đều nằm trong 12 chunk đóng băng (0 ID lạ); đây là **kiểm tra định danh**, không tự chứng minh mọi câu diễn giải đúng. Văn bản Elasticsearch có lỗi OCR/mã hóa; không reindex trong lượt này.

## Luồng sinh viên thật trên image cuối

Gọi `POST /api/ai/query` với tài khoản tạm, `requestedMode=RAG`, `courseId=CSD201`, `persist=true`.

| Câu hỏi | Kết quả | Đối chiếu |
| --- | --- | --- |
| `Bắt đầu bài 1: Singly Linked Lists`, lượt 1 | `AI_UNAVAILABLE / INCOMPLETE`, 0 nguồn | Không phát bài khi validation không đạt. |
| Cùng câu hỏi, tài khoản tạm khác, lượt 2 | `ANSWERED / VERIFIED`, 6 source evidence, 3.599 ký tự | Có `element/next/head/tail/size`, nhánh rỗng của thêm/xóa, bài tập điền `addFirst`; quiz Q1=B, Q2=A, Q3=D theo đối chiếu thủ công. Cả 6 chunk ID nằm trong bộ 12 nguồn. Bài vẫn thiên về liệt kê thao tác, ít ví dụ chạy qua trạng thái; `VERIFIED` không chứng minh đạt chiều sâu sư phạm. |
| `Hôm nay tôi muốn học chương Fundamental Data Structures` | Lộ trình 5 mục, không phải bài giảng | Fixture MongoDB tạm thiếu outline toàn chương; lộ trình chứa mục điều hướng và sai thứ tự. Không thể suy ra hành vi chính xác trên dữ liệu MongoDB thật từ thử nghiệm này. |

Hai lượt section khác nhau cho thấy độ ổn định chưa đủ. Lượt image ngay trước đó có quiz `removeLast` mơ hồ dù status `VERIFIED`; đó là bằng chứng validator còn false approval.

## Các môn khác

- CSD201 Object-Oriented Design `2.1 Goals, Principles, and Patterns`: 10 chunk, 8.924 ký tự context vào writer đủ 8.924; image cuối sinh `PARTIAL`, 3.377 ký tự, có guided practice và 3 quiz. Đọc thủ công thấy giải thích abstraction/encapsulation/modularity có nguồn, nhưng không gắn nhãn học thuật độc lập. Metadata MongoDB tạm chỉ là bản 3.2 nên citation OOD **chưa được xác minh với bản tài liệu MongoDB đúng**.
- DBI202 Functional Dependencies: 11 chunk, 10.664 ký tự context; lượt trung gian writer chỉ nhận 8.879. Lượt đó từng `VERIFIED` dù có ví dụ thêm giá trị `130` không ở nguồn đóng băng và citation metadata thiếu. Image cuối trả `INCOMPLETE`, không phát bài. Đây là cải thiện an toàn, không phải đã dạy được bài.
- Fundamental Data Structures ở cấp chương: chỉ kiểm tra lộ trình như trên, chưa có bài tuần tự hoàn chỉnh.
- Index hiện có chỉ chứa các môn khoa học máy tính/công nghệ. Không có tập tài liệu toán, vật lý, lịch sử hoặc ngoại ngữ độc lập để xác minh tính tổng quát qua ngành học. **Không thể xác nhận yêu cầu này**.

## Test và giới hạn

- Backend full suite sau thay đổi production: **1.123 tests, 0 failures, 0 errors, 3 skipped**. Sau đó thêm một regression test fail-closed nguồn bị cắt; lớp test liên quan chạy lại thành công. Tổng XML hiện có 1.124 test, nhưng không gọi đây là một lần full suite 1.124 test.
- FE trước lượt sửa backend cuối: 233 contract tests + 8 test liên quan answer status qua, Vite build qua. Không thay FE sau đó.
- Đã chạy real LLM, không lấy mock làm chứng cứ chất lượng. Không đo p50/p90, token/cost hoặc chất lượng trên holdout từ số lượt nhỏ này.
- Chưa thử nộp quiz → chấm → điều chỉnh hướng dạy trên trình duyệt. Chưa chứng minh ví dụ AI tạo là đúng ở mọi ngành. Chưa có staged generation hoặc learning-unit decomposition cho section dài. Cần đánh giá độc lập các lựa chọn quiz, code/procedure và mục tiêu học tập trước khi gọi `VERIFIED` là đạt học thuật.

## File bằng chứng

Thư mục `AI_Turtor_BE/target/lesson-eval-2026-12-14/` giữ `source.txt`, `request.json`, `response.json`, `response-final2.json`, `response-repeat.json`, `response-release-csd.json`, `response-release-ood.json`, `response-release-dbi.json`, `response-release-student-section.json`, `response-release-student-section-repeat.json`, `response-release-student-chapter.json` và các request của OOD/DBI. `target/` có thể bị dọn bởi build sạch; nên sao chép bằng chứng sang kho lưu đánh giá trước khi chạy `mvn clean`.
