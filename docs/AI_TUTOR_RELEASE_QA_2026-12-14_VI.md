# AI Tutor: kiểm tra chất lượng và khả năng phát hành (14/12/2026)

> Báo cáo này ghi trạng thái ở đầu ngày. Kết quả rebuild, real LLM evaluation và API sinh viên mới hơn nằm trong [AI_TUTOR_LESSON_RUNTIME_EVAL_2026-12-14_VI.md](AI_TUTOR_LESSON_RUNTIME_EVAL_2026-12-14_VI.md). Nhận định dưới đây rằng API chưa deploy và chưa có thử nghiệm đầu cuối đã lỗi thời.

## Kết luận

**Chưa đủ bằng chứng để phát hành như một gia sư AI đã được kiểm chứng về chất lượng học thuật.** Các kiểm thử tự động và build đã qua, nhưng chưa có nhãn đánh giá độc lập trên tài liệu mới, chưa có thử nghiệm đầu cuối trong môi trường cô lập, và đáp án quiz chưa được kiểm tra ngữ nghĩa độc lập trước khi lưu. Không dùng số test làm điểm chất lượng giáo dục.

Không commit/push, không sửa MongoDB, không reindex, không xóa tài liệu/embedding/tiến độ học trong lượt này. API local đang chạy từ image trước lượt QA này; mã mới chưa được deploy.

## Nguyên nhân và thay đổi

| Mức | Nguyên nhân xác nhận | Thay đổi / trạng thái |
| --- | --- | --- |
| Cao | `CourseChapterOutline` và cache dùng slug của **tiêu đề** làm khóa. Hai “Introduction” trong hai nguồn khác nhau cùng một khóa. | `CourseChapterExcerptCache` phát hiện va chạm và loại cả hai khỏi preview; `ChapterOutlineService` từ chối dùng mentor excerpt cũ của khóa mơ hồ. Đây là bảo vệ fail-closed, **chưa** cho chọn riêng từng mục trùng tên. Cần định danh theo tài liệu + đường dẫn mục. |
| Cao | `QuizQuestionAuthor` kiểm tra quote có thật và đáp án khớp một option, nhưng không chứng minh option đó đúng hoặc duy nhất đúng. | Bắt buộc có lời giải; giữ nguyên chữ Nhật/Hàn/Nga thay vì xóa. Kiểm tra đáp án ngữ nghĩa vẫn là release blocker. |
| Cao | Grounding reviewer xác minh từng phát biểu và evidence, còn độ **đầy đủ sư phạm theo mục tiêu** chưa có nhãn/đánh giá độc lập. | Mở rộng bộ eval có sẵn với nhãn về mục tiêu, mâu thuẫn, citation, assessment, chiều sâu và scope. Giá trị trống được báo là chưa đánh giá. Chưa thêm một reviewer LLM tự chấm với độ tin cậy giả. |
| Trung bình | `vitest run` chạy 77 tệp tuần tự, nhiều import jsdom/Ant Design. Lần trước bị dừng khi đang tiến triển. | Không đổi cấu hình để che test. Chạy đến khi thoát 0; không tái hiện hang. Cảnh báo jsdom `getComputedStyle` không làm suite thất bại. |

Các sửa trước lượt này về chọn section theo ID, kiểm soát context dài và grounding vẫn được giữ nguyên. Không thêm quy tắc sản xuất theo tên môn/chương/sách.

## Kết quả thực chạy

| Kiểm chứng | Kết quả |
| --- | --- |
| Backend `mvn -q test` trong Docker | **1.109 tests, 0 failures, 0 errors, 3 skipped**. Sau đó chỉ đổi thứ tự publish cờ ambiguity trong cache; test tập trung cần chạy lại trước deploy. |
| Frontend `npm.cmd run check` | Thoát 0: lint; **233/233 contract tests**; **274/274 Vitest tests, 77/77 files**; Vite build thành công. Vitest mất **288,96 giây**; lượt chạy riêng trước đó mất 264,21 giây. |
| Eval kit Python | **17/17 tests** qua với Python 3.12 Alpine trong Docker; gồm nhãn chất lượng mới và audit title collision. |
| Elasticsearch metadata audit | Đọc index `course_material_vectors_nemotron_3_5_embed_1b_2048`: 18.235 docs, trừ 32 approved-knowledge docs còn **18.203 chunk** thuộc 10 course; **19 khóa tiêu đề có trên một định danh nguồn**. Mapping index không có trường trang chính xác; audit ghi thiếu trang cho 18.203/18.203 chunk. Va chạm là *ứng viên cần duyệt*, có thể chứa heading nhiễu. |
| Semantic/assessment thực tế | **Chưa có số đo**: không chạy mô hình trên tập tài liệu mới có người chấm. |
| Upload → feedback đầu cuối | **Chưa chạy** trong môi trường cô lập. Bộ eval hiện có chỉ replay retrieval/frozen-answer/query; không bao trùm upload, indexing, FE, nộp quiz, feedback. |

## Phương pháp chấm cho cổng phát hành

Chọn ít nhất 35 ca mới, từ ít nhất bảy nhóm: lập trình, toán, khoa học tự nhiên, khoa học máy tính, khoa học xã hội/nhân văn, học ngôn ngữ và tài liệu giáo dục tiếng Việt. Mỗi nhóm tối thiểu năm ca; trộn PDF có/không TOC, tài liệu ngắn/dài và heading trùng. Giữ riêng holdout; hai người chấm độc lập và phân xử bất đồng. Với mọi tỷ lệ, báo cả tử số, mẫu số, khoảng Wilson 95% và số ca chưa gán nhãn. Tài liệu, câu hỏi, phiên bản index, model và cấu hình phải được lưu trong manifest của lượt đo.

| Chỉ số | Cách tính / nguồn |
| --- | --- |
| Factual grounding | `1 - hallucination_rate` trên câu trả lời đã gán nhãn, tách ca từ chối/bận/lỗi. |
| Mâu thuẫn nghiêm trọng | Số câu trả lời được người chấm xác nhận có mâu thuẫn nguồn / số câu đã chấm trường này. Mục tiêu phát hành đề xuất: **0** ca. |
| Mục tiêu học tập được giải thích | Tổng mục tiêu **được giải thích có ý nghĩa** / tổng mục tiêu người chấm xác định từ nguồn. Chỉ nhắc từ khóa không tính. Ghi mục tiêu thiếu và evidence refs. |
| Retrieval scope | Tỷ lệ ca có passage đúng tài liệu/mục; xem thêm `recall@k` và `hit@k` trên relevant chunk IDs. |
| Citation support | Tỷ lệ câu trả lời có mỗi trích dẫn được đối chiếu với passage gốc; số trang chỉ được coi chính xác khi xác minh từ PDF gốc. |
| Assessment correctness | Tỷ lệ quiz có đáp án duy nhất, lời giải phù hợp, không mơ hồ và đúng mục tiêu đã dạy. Ghi riêng toán/code cần tính hoặc chạy an toàn khi có công cụ kiểm chứng. |
| Exercise schema | Tỷ lệ bài tập có format hợp lệ, placeholder/đáp án thay thế xử lý được. |
| Pedagogical depth | Người chấm đánh giá phần giải thích, cơ chế/quan hệ/ví dụ khi phù hợp; thống kê theo nhóm môn. |
| Cross-subject | Báo các chỉ số trên **từng** nhóm môn, không chỉ tổng gộp. |
| E2E completion | Số workflow upload→feedback hoàn tất / số workflow thử, không thay bằng unit test. |
| Hiệu năng | p50/p90 latency, LLM calls, input/output tokens mỗi lượt; thiếu usage phải ghi riêng. |

Các cột chất lượng trong `output_labels.csv` là tùy chọn để không phá file nhãn cũ. Người chấm điền `evidence_refs`, `missing_objectives`, `repair_recommendation` và các verdict; ô trống **không** được tính là pass. Các cổng tỷ lệ cần ngưỡng thống nhất trước khi mở holdout, không đặt ngưỡng sau khi xem kết quả.

## Di trú metadata: dry run, không reindex toàn bộ

1. Chạy audit chỉ đọc và xuất kết quả vào `eval-data/` (được git ignore). Duyệt thủ công 19 khóa va chạm: loại heading nhiễu, xác định tài liệu/chương/mục thật.
2. Thiết kế khóa ổn định từ `documentId/materialId + đường dẫn section + vị trí nguồn`, lưu parent ID và page/source span. Không đổi khóa outline đã được giảng viên xác nhận hoặc tiến độ sinh viên nếu chưa có bảng ánh xạ.
3. Backfill metadata từ tài liệu gốc theo từng document. Tận dụng embedding còn tương thích; cập nhật metadata index theo từng batch có kiểm tra số chunk và rollback. Chỉ xử lý lại tài liệu thiếu cấu trúc. **Repo hiện chưa có lệnh backfill metadata an toàn được kiểm chứng**, nên không chạy `reindex-all.sh` cho vấn đề này.
4. Thử trên bản sao Mongo/Elasticsearch, đo lại collision, citation và câu trả lời; sau đó mới đề xuất migration dữ liệu thật để người dùng duyệt.

## Lệnh tái hiện (PowerShell, từ `D:\Ai_Turtor\Ai_Turtor`)

```powershell
docker run --rm -v 'D:\Ai_Turtor\Ai_Turtor\AI_Turtor_BE:/workspace' -v 'C:\Users\Asus\.m2:/root/.m2' -w /workspace maven:3.9.9-eclipse-temurin-17 mvn -q test
cd Ai_Turtor_FE
npm.cmd run check
cd ..\AI_Turtor_BE
docker run --rm -v 'D:\Ai_Turtor\Ai_Turtor\AI_Turtor_BE:/workspace' -w /workspace python:3.12-alpine python -I -m unittest discover -s scripts/eval/tests -v
docker run --rm -v 'D:\Ai_Turtor\Ai_Turtor\AI_Turtor_BE:/workspace' -w /workspace python:3.12-alpine python -I scripts/eval/audit_hierarchy.py --base-url http://host.docker.internal:9200 --index course_material_vectors_nemotron_3_5_embed_1b_2048
```

`scripts/eval/README.md` có lệnh replay có giới hạn ngân sách. Chỉ dùng tài khoản và tài liệu test trên môi trường cô lập; không dùng tài khoản sinh viên hiện có để thử upload/đăng nhập vì có thể thay đổi phiên và tiến độ thật.

## Phân loại trạng thái

| Yêu cầu | Trạng thái |
| --- | --- |
| Grounding từng phát biểu, source citation và repair có giới hạn trong pipeline hiện có | Đã triển khai và được unit test; chất lượng LLM thực tế **chưa kiểm chứng độc lập**. |
| Scope theo ID khi metadata có đủ; từ chối heading mơ hồ | Đã triển khai và kiểm thử. Chọn riêng mọi heading trùng: **một phần**. |
| Mục tiêu học tập rút từ nguồn và kiểm tra độ đầy đủ ngữ nghĩa khi chạy thật | **Một phần**: prompt/outline có hỗ trợ; chưa có cổng ngữ nghĩa độc lập đáng tin cậy. |
| Độ đúng/không mơ hồ của mọi quiz | **Một phần**: quote, option, lời giải và schema tối thiểu; chưa có xác minh ngữ nghĩa độc lập. |
| Frontend full verification | **Đã kiểm chứng**. |
| Bộ eval chất lượng và metadata audit chỉ đọc | **Đã triển khai và kiểm thử offline**; số liệu học thuật mới chưa thu thập. |
| E2E trên tài liệu mới, upload đến feedback | **Chưa triển khai đầy đủ / chưa chạy**; cần môi trường và tài khoản test cô lập. |
| Di trú metadata và exact page | **Bị chặn ở dữ liệu thật** cho đến khi có backfill an toàn và phê duyệt; không cần full reindex trước khi kiểm tra từng tài liệu. |

### Giới hạn còn lại

Prompt/validator còn dùng nhãn tiếng Việt, heading đánh số và quiz A–D ở những luồng phục vụ giao diện tiếng Việt. Một số quy tắc format là hợp đồng UI, nhưng chưa hỗ trợ mọi định dạng đánh giá ngôn ngữ/toán học. Loader RAM hiện đọc tối đa 4.000 chunk/course, có thể bỏ sót phần cuối của môn lớn. Không có bộ thực thi an toàn cho code/toán để xác minh đáp án tổng quát. Reviewer LLM hiện tại có thể bỏ sót diễn giải sai; nó không phải chứng minh đúng tuyệt đối. Chưa có đánh giá thực nghiệm trên tài liệu chưa từng thấy nên chưa thể tuyên bố tổng quát hóa qua mọi ngành.
