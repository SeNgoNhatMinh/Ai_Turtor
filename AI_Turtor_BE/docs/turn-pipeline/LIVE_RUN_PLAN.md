# Kế hoạch chạy live cho turn pipeline

**Chưa chạy lần nào.** Mỗi lần chạy với model thật phải có:
- Ngân sách đã được nhóm ký duyệt. Quy trình nằm ở `scripts/eval/README.md`, mục 3.
- Backend trên máy local hoặc staging. **Không chạy vào production.**

Mock và test offline chỉ chứng minh cấu trúc, ngân sách và luồng điều khiển. Chúng không chứng minh
chất lượng giảng, tốc độ, hay hiệu quả học tập.

## 1. Bật, tắt và rollback

| Biến môi trường | Mặc định | Ý nghĩa |
|---|---|---|
| `TUTOR_TURN_PIPELINE_ENABLED` | `false` | `true`: request chat đi đường mới (W2 → W1 → W3). `false`: đường cũ. |
| `TUTOR_TURN_PIPELINE_DEADLINE_SECONDS` | `170` | Hạn của cả lượt, gồm mọi call, lần thử lại và lần sửa. |
| `TUTOR_TURN_PIPELINE_MAX_REPAIRS` | `1` | Số lần sửa tối đa. Bản sửa luôn được kiểm lại. |
| `LLM_QUOTA_GROQ_GPT_OSS_120B_TPM` / `_RPM` | `8000` / `30` | Quota mỗi phút của nhóm `groq:openai/gpt-oss-120b`. Đây là số của free tier, chưa kiểm lại; phải lấy số thật trên console Groq của tổ chức. |
| `LLM_QUOTA_GROQ_GPT_OSS_20B_TPM` / `_RPM` | `8000` / `30` | Như trên, cho gpt-oss-20b. |
| `LLM_RATE_LIMIT_RETRY_MAX_SECONDS` | `8` | Khi gặp 429, chỉ chờ một lần, và chỉ khi thời gian chờ không vượt mức này. |
| `llm.quota.groups.<providerId>` | rỗng | Gộp các provider dùng chung một org/project vào một nhóm quota. Mặc định, mọi key Groq của cùng một model tính là **một** nhóm. |
| `llm.profiles.<provider hoặc model>` | rỗng | Ghi đè context window, completion limit, và giới hạn input của ứng dụng (chỉ được hạ xuống). |

Chỉ cần đặt `TUTOR_TURN_PIPELINE_ENABLED` rồi restart backend. Nhóm tự quyết khi nào làm việc này
trên môi trường thật; thay đổi lần này không đụng tới production.

Rollback: đặt `TUTOR_TURN_PIPELINE_ENABLED=false` rồi restart. Rollback có các giới hạn sau:
- Đường cũ không có những gì đường mới bổ sung:
  - Trạng thái lượt học.
  - Cổng cache theo plan. Đường cũ dùng cổng cũ `isSharedStandaloneQuestion`.
  - Validator theo action.
  - Lần sửa có kiểm lại.
  - Deadline cho cả lượt.
- Dữ liệu trong `harness_turn_states` vẫn còn trong Mongo nhưng không còn ai đọc.
- Câu hỏi đang chờ chỉ hết hạn theo số lượt có kế hoạch (3 lượt), không theo thời gian. Nếu tắt cờ
  rồi bật lại giữa một hội thoại, câu hỏi cũ có thể vẫn được coi là đang mở. Trường hợp này chưa được kiểm.
- Không đường nào còn stream nháp. Muốn có lại `AnswerStreamHub` thì phải đổi code; không có cờ nào bật lại được.

## 2. Số lần gọi model logic mỗi lượt (đếm từ code, đường mới)

| Bước | Số lần gọi | Điều kiện |
|---|---|---|
| Chuẩn hoá câu hỏi | 0–1 | Chỉ với câu tiếng Việt không dấu, chưa có trong cache, và LLM chuẩn hoá đang bật |
| Phân loại intent | 0–1 | 0 khi n8n gửi kèm `harnessMode` |
| Cổng phạm vi khoá học | 0–2 | Chỉ với câu hỏi tự do; có thể kiểm lại một lần |
| Viết lại truy vấn (retrieval) | 0–1 | Giữ nguyên như đường cũ |
| W2 planner | 0 | Chạy bằng luật. Chưa có refiner gọi LLM. |
| W1 viết | 1, cộng 1 nếu phải sửa | Sửa tối đa `max-repairs` lần |
| W3 kiểm bài và probe | 1 lần cho mỗi phần 3.000 ký tự; mỗi phần được thử lại 1 lần nếu verdict không hợp lệ | Bản sửa được kiểm lại theo cùng quy tắc |
| Quiz dài | 1–3 | Chỉ khi plan yêu cầu (`longQuizRequested`) |
| Bài tập hướng dẫn | 0–1 | Khi plan chờ sinh viên làm bài tập mà W1 chưa viết bài tập dùng được |
| Tiêu đề học sâu | 0 nếu lấy từ danh mục chương; 1–3 nếu do model viết | Model chỉ viết khi ở chế độ `LESSON_DEEP_PATH` |
| Kiểm phần bổ sung | 1–2 lần cho mỗi phần 3.000 ký tự | Khi có quiz, bài tập hoặc tiêu đề do model viết |

Các tình huống thường gặp:
- Gợi ý (HINT) hoặc kiểm bài làm (CHECK_ATTEMPT), không phải sửa: W1 1 lần + W3 1 lần = 2 lần.
- Có thêm các bước phía trước (thường 1–3 lần): khoảng 5 lần tổng.
- Trần cho một ca `e2e` khi không yêu cầu quiz hay học sâu: khoảng 19 lần. Đó là 5 lần ở các bước phía trước,
  W1 2 lần, và W3 tối đa 12 lần (bài dài 3 phần, sửa một lần, phần nào cũng phải thử lại).
- Trần khi có quiz, bài tập và tiêu đề học sâu: khoảng 30 lần. Ngân sách mẫu dùng số này.

Mỗi lần gọi logic có thể thử tối đa `LLM_MAX_PROVIDER_ATTEMPTS` (8) provider. Đường cũ, theo
`scripts/eval/evalkit/budget.py`: `e2e` dự kiến 9 lần, trần 26.

## 3. Đo một lượt hỏi (`e2e`): so đường cũ với đường mới trên cùng bộ ca

```bash
cd AI_Turtor_BE
cp scripts/eval/budget.turn-pipeline.example.json eval-data/budget.approved.json   # nhóm điền và ký duyệt
python3 -I scripts/eval/run_eval.py estimate --mode e2e --cases eval-data/candidates/candidates.selected.jsonl \
  --budget eval-data/budget.approved.json
```

Ví dụ với 10 ca, theo công thức của `budget.py` và các số trong ngân sách mẫu:

| Chỉ số | Dự kiến | Trần |
|---|---|---|
| Số lần gọi logic | 50 | 300 |
| Token | khoảng 205.000 | khoảng 2,1 triệu |

Ở 8.000 TPM, phần dự kiến mất khoảng 26 phút.

1. Lượt nền: backend chạy với `TUTOR_TURN_PIPELINE_ENABLED=false`.
2. Lượt mới: restart backend với `TUTOR_TURN_PIPELINE_ENABLED=true`. Mỗi lượt dùng một thư mục `--out` riêng.

```bash
APP_EVAL_ENDPOINTS_ENABLED=true TUTOR_ANSWER_CACHE_ENABLED=false TUTOR_TURN_PIPELINE_ENABLED=true \
  mvn spring-boot:run > eval-data/backend-turn.log 2>&1
python3 -I scripts/eval/run_eval.py run --mode e2e --cases eval-data/candidates/candidates.selected.jsonl \
  --out eval-data/runs/e2e-turn-1 --budget eval-data/budget.approved.json \
  --backend-log eval-data/backend-turn.log --git-commit "$(git rev-parse --short HEAD)" --live
```

Đọc kết quả ở ba chỗ:
- Dòng `turn_pipeline` trong log backend: `action`, `verification`, `writerCalls`, `repairs`, `rejectedRule`.
- Dòng `LLM token usage`: số token thật, nếu provider trả về.
- Sau đó gán nhãn và chấm như `scripts/eval/README.md` mục 5.

Giới hạn của runner hiện có:
- `e2e` gửi `persist=false`. Vì vậy không có trạng thái nào được ghi, và lượt nào cũng là lượt đầu
  (thường là EXPLAIN).
- `/api/admin/eval/frozen-answer` không truyền `TurnPlan`, nên chế độ `frozen` chỉ đo đường cũ.

## 4. Hội thoại nhiều lượt (đo các hành động có trạng thái)

Chưa có runner cho phần này. Hai cách đo:
- Chạy tay trên giao diện sinh viên, bằng **tài khoản thử** trên local hoặc staging, với cờ bật.
- Viết runner gửi `persist=true` với cùng một `conversationId`.

Cả hai cách đều ghi hội thoại vào database đó, nên nhóm cần quyết trước. Ngân sách: khoảng 5 lần
gọi logic cho mỗi lượt. 5 kịch bản dưới đây, khoảng 20 lượt, cần khoảng 100 lần gọi.

| Kịch bản | Các lượt | Cần thấy trong log `turn_pipeline` / response |
|---|---|---|
| Trả lời sai | Hỏi khái niệm → chọn sai đáp án probe → "ôn lại" | EXPLAIN có probe → lỗi được ghi → RETEACH dạy lại đúng lỗi đó, không dùng chung, ví dụ lấy từ tài liệu |
| Xin gợi ý | Còn probe đang mở → "cho em gợi ý" | HINT gắn với đúng item; câu trả lời ngắn, không giảng lại cả bài; item vẫn mở |
| Đã hiểu | Trả lời đúng probe | CHECK_ATTEMPT đóng item; mức hỗ trợ do giáo viên đặt không đổi |
| Đổi chủ đề rồi quay lại | Hỏi chủ đề khác → "quay lại câu break: đáp án là C" | Chủ đề khác: EXPLAIN, không dùng chung (`not-shared:learner-state`). Quay lại: CHECK_ATTEMPT đúng item cũ. |
| Thiếu evidence | Hỏi điều tài liệu không có | `verification=NOT_COVERED`; không bịa; trạng thái không đổi |

Kết quả offline của 5 kịch bản này nằm ở `TutorDialogueScenarioTest` và `TutorQueryPlannedTurnTest`
(planner và state thật, model giả).
