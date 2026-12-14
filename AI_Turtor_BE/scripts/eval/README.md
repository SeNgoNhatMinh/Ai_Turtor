# Bộ đánh giá chất lượng trả lời: giai đoạn 1

Bộ công cụ này đo **tỷ lệ bịa**, **tỷ lệ từ chối đúng** và **tỷ lệ từ chối nhầm** của AI Tutor trên các ca do nhóm gán nhãn. Mục đích là có số đo nền trước khi sửa code production. Kết quả điều tra code và các thay đổi nằm ở [REMEDIATION_CHECKPOINT.md](REMEDIATION_CHECKPOINT.md). Cách gán nhãn nằm ở [LABELING_GUIDE.md](LABELING_GUIDE.md).

Mọi thứ chỉ dùng thư viện chuẩn của Python 3.9 trở lên và mongosh. Dữ liệu riêng tư (bản xuất, ca ứng viên, nhãn, kết quả chạy) để trong `AI_Turtor_BE/eval-data/`, thư mục này đã được git bỏ qua.

## Quy trình và các điểm dừng

| Bước | Ai làm | Lệnh | Gọi API? |
|---|---|---|---|
| 1. Xuất dữ liệu | Nhóm, khi đã có quyền | `mongosh … --file scripts/eval/export_traces.js` | Không |
| 2. Ẩn danh và chọn khoảng 60 ca | Nhóm hoặc agent | `build_candidates.py` | Không |
| 3. **Gán nhãn, tách tập holdout** | **Nhóm** | Sửa `case_labels.csv` và `output_labels.csv` | Không |
| 4. **Duyệt ngân sách API** | **Nhóm** | Điền `eval-data/budget.approved.json` | Không |
| 5. Đo nền | Nhóm hoặc agent | `run_eval.py run --mode observed / retrieval / frozen / e2e` | Có, trừ `observed` |
| 6. Gán nhãn các câu trả lời mới | Nhóm | `run_eval.py review-sheet` | Không |
| 7. Tính chỉ số | Bất kỳ ai | `run_eval.py score` | Không |

Agent dừng sau bước 2 và chỉ làm tiếp khi nhóm đã xong bước 3 và 4.

## 1. Xuất dữ liệu (chỉ đọc)

Nên dùng tài khoản Mongo chỉ có quyền đọc. Script chỉ gọi `find` và `findOne`, và **không bao giờ đọc** các câu `harness_gold_qa` có `holdout: true`.

```bash
cd AI_Turtor_BE && mkdir -p eval-data/raw
SINCE=2026-11-01 LIMIT=400 mongosh "$MONGO_URI" --quiet --file scripts/eval/export_traces.js > eval-data/raw/export.jsonl
```

File xuất **vẫn còn dữ liệu cá nhân**. Không gửi file này cho ai, và không dán vào công cụ AI nào.

Giới hạn đã biết:
- Trace của worker không mang id của request hay conversation (xem N3 trong checkpoint). Vì vậy script ghép theo khung thời gian từ lúc sinh viên gửi câu hỏi đến lúc tutor trả lời.
- Nếu có hai pipeline cùng kết thúc trong khung đó, ca được đánh dấu `trace_ambiguous` và không gắn trace.

## 2. Ẩn danh và chọn ca

```bash
python3 -I scripts/eval/build_candidates.py --raw eval-data/raw/export.jsonl --out eval-data/candidates
```

Script làm các việc sau:
- **Thay dữ liệu cá nhân:**
  - Họ tên, MSSV, email, số điện thoại của những người có trong bản xuất được thay bằng `[NGƯỜI]`, `[MSSV]`, `[EMAIL]`, `[SĐT]`.
  - Script còn quét thêm theo mẫu để bắt email, MSSV và token mà danh sách người dùng bỏ sót.
- **Đổi id:** id người dùng và id hội thoại được đổi thành mã giả có salt. Salt lưu ở `eval-data/.pseudonym-salt`, cần giữ kín.
- **Kiểm tra sót:** script đếm số chỗ có thể còn dữ liệu cá nhân và thoát với mã 2 nếu còn.
- **Gắn thẻ gợi ý theo luật đơn giản**, ví dụ `student_disputed`, `verifier_not_covered`, `cache_hit`, `pinned_lesson`, `vi_question_en_material`. Thẻ **không phải nhãn**, chỉ dùng để chọn ca đa dạng.
- **Chọn khoảng 60 ca** theo hạn mức của từng nhóm thẻ, có cả câu trả lời bình thường để phát hiện từ chối nhầm.
- **Sinh file cho nhóm:** `review/<case_id>.md` để đọc từng ca, cùng hai bảng nhãn trống.

Sau khi đã có `candidates.all.jsonl`, nên xoá `eval-data/raw/export.jsonl`.

## 3. Ngân sách API

Mỗi lượt hỏi gọi khoảng 8 lần LLM logic (tối đa khoảng 16), và mỗi lần có thể thử tới 8 provider (giả thuyết H9 trong checkpoint).

```bash
cp scripts/eval/budget.example.json eval-data/budget.approved.json   # nhóm điền và ký duyệt
python3 -I scripts/eval/run_eval.py estimate --mode e2e --cases eval-data/candidates/candidates.selected.jsonl \
  --budget eval-data/budget.approved.json
```

`run` không gửi gì cả trừ khi có đủ ba điều kiện:
- Có cờ `--live`.
- Ngân sách có `approved_by`, `approved_at` và mọi giới hạn lớn hơn 0.
- Host là máy nội bộ (localhost hoặc IP mạng riêng). Muốn chạy staging thì phải ghi rõ `--allow-host <host>`. **Không chạy vào production.**

Trong khi chạy, runner tự giữ giới hạn:
- Dừng **trước** một ca có thể làm vượt `max_logical_calls`, `max_estimated_tokens`, `max_cases` hoặc `deadline_minutes`.
- Gặp HTTP 429 thì chờ theo `Retry-After` (tối đa 120 giây), thử lại một lần, rồi dừng cả lượt chạy.
- Ba lỗi liên tiếp thì dừng.
- Các ca chạy tuần tự, nghỉ `min_interval_seconds` giữa hai ca.

## 4. Chạy

Backend để đo phải chạy trên máy local hoặc staging với các thiết lập sau:

```bash
APP_EVAL_ENDPOINTS_ENABLED=true \
TUTOR_ANSWER_CACHE_ENABLED=false \
mvn spring-boot:run > eval-data/backend.log 2>&1
```

- `APP_EVAL_ENDPOINTS_ENABLED=true` bật hai route admin. Mặc định là `false`, và **không bật trên Railway**.
- `TUTOR_ANSWER_CACHE_ENABLED=false` để đo phần sinh câu trả lời mà không bị cache che. Ca dùng để đo cache thì chạy riêng, với cache bật.

| Chế độ | Endpoint | Token cần có | Đo gì |
|---|---|---|---|
| `observed` | Không có | Không cần | Câu trả lời production đã đưa ra. Đây là số nền miễn phí. |
| `retrieval` | `POST /api/admin/eval/retrieval` | `EVAL_ADMIN_TOKEN` | recall@k. Đồng thời ghi `frozen_material.jsonl`. |
| `frozen` | `POST /api/admin/eval/frozen-answer` | `EVAL_ADMIN_TOKEN` | Sinh câu trả lời, kiểm tra và áp các guard trên tài liệu đã đóng băng, không qua cache. |
| `e2e` | `POST /api/ai/query` (`persist=false`) | `EVAL_STUDENT_TOKEN` | Toàn bộ pipeline: định tuyến, scope, truy xuất, sinh câu trả lời, kiểm tra. |

```bash
python3 -I scripts/eval/run_eval.py run --mode observed --cases eval-data/candidates/candidates.selected.jsonl \
  --out eval-data/runs/observed
python3 -I scripts/eval/run_eval.py run --mode retrieval --cases … --out eval-data/runs/retrieval-1 \
  --budget eval-data/budget.approved.json --backend-log eval-data/backend.log --git-commit "$(git rev-parse --short HEAD)" --live
python3 -I scripts/eval/run_eval.py run --mode frozen --cases … --material eval-data/runs/retrieval-1/frozen_material.jsonl \
  --out eval-data/runs/frozen-1 --budget eval-data/budget.approved.json --backend-log eval-data/backend.log --live
```

Một số lưu ý:
- **`--backend-log`:** runner đếm các dòng `LLM generation succeeded` / `All eligible LLM providers failed` mà backend ghi thêm trong lúc chạy mỗi ca. Nhờ vậy biết được số lần gọi LLM và **model thật** đã trả lời; trace hiện chỉ ghi `active-provider-chain`. Cách đếm này chỉ đúng khi không ai khác dùng backend đó cùng lúc.
- **Số token mỗi lượt:** từ giai đoạn 2, backend ghi dòng `LLM token usage` cho mỗi lần gọi provider, và runner cộng các dòng này lại cho từng ca. Backend chạy code cũ thì không có dòng này.
- **Chạy lại:** lệnh `run` chạy lại sẽ bỏ qua các ca đã xong. `--retry-errors` chỉ chạy lại những ca có kết quả cuối là ERROR. Một thư mục `--out` chỉ dùng cho một cấu hình.
- **Chế độ `e2e`:** chỉ hỏi một lượt, không phát lại hội thoại cũ. Tài khoản sinh viên dùng để đo nên có hạn mức câu hỏi đủ lớn.

## 5. Gán nhãn câu trả lời mới và tính chỉ số

```bash
python3 -I scripts/eval/run_eval.py review-sheet --run eval-data/runs/frozen-1 --cases … \
  --output-labels eval-data/labels/output_labels.csv --out eval-data/labels/to_label_frozen-1.csv
python3 -I scripts/eval/run_eval.py score --run eval-data/runs/frozen-1 \
  --case-labels eval-data/labels/case_labels.csv --output-labels eval-data/labels/output_labels.csv \
  --baseline-run eval-data/runs/observed --report eval-data/reports/frozen-1.json
```

Ba chỉ số chính, với mẫu số ghi rõ (định nghĩa trong `evalkit/metrics.py`):

| Chỉ số | Tử số | Mẫu số |
|---|---|---|
| Tỷ lệ bịa | Câu trả lời ANSWERED có ít nhất một ý không được tài liệu hỗ trợ | Câu trả lời ANSWERED đã có nhãn của người |
| Từ chối đúng | Ca cần REFUSE mà đầu ra là REFUSED | Mọi ca cần REFUSE, **kể cả ca BUSY/ERROR** |
| Từ chối nhầm | Ca cần ANSWER mà đầu ra là REFUSED | Mọi ca cần ANSWER, **kể cả ca BUSY/ERROR** |

Báo cáo đi kèm:
- Khoảng tin cậy Wilson 95%.
- Ca PARTIAL tính riêng.
- Số ca tốt lên, xấu đi, không đổi và chưa rõ so với lượt đo nền.
- recall@k và hit@k.
- Phân bố độ trễ, số lần gọi LLM mỗi lượt, và các model đã gặp.

Với khoảng 60 ca, **chỉ đọc khoảng tin cậy**. Không kết luận "có ý nghĩa thống kê".

## Bảo vệ tập holdout

`score` từ chối mọi file `case_labels.csv` có dòng `split=holdout`, trừ khi có `--final-gate`. Cờ này chỉ nhóm dùng, ở cổng nghiệm thu cuối. File nhãn holdout phải để **ngoài** thư mục làm việc của agent.

## Kiểm thử

### Nhãn chất lượng học thuật bổ sung

`review-sheet` nay thêm các cột tùy chọn `learning_objectives_total`,
`learning_objectives_explained`, `missing_objectives`, `critical_contradiction`,
`retrieval_scope_correct`, `citations_supported`, `assessment_correct`,
`exercise_schema_valid`, `pedagogical_depth_adequate`, `evidence_refs` và
`repair_recommendation`. Người chấm đối chiếu từng mục tiêu với nguồn gốc và
câu trả lời; chỉ nhắc lại thuật ngữ không tính là đã giải thích. `score` báo
`quality_gates` với tử số, mẫu số và số ca chưa đánh giá. File nhãn cũ vẫn đọc
được; trường để trống không được tính là đạt.

Audit metadata Elasticsearch chỉ đọc:

```bash
python3 -I scripts/eval/audit_hierarchy.py --index course_material_vectors_nemotron_3_5_embed_1b_2048
```

Audit chỉ lấy ID/tiêu đề/vị trí nguồn, không lấy nội dung hoặc embedding. Khóa
tiêu đề trùng là ứng viên cần người duyệt, chưa phải lệnh di trú. Xem kế hoạch
và giới hạn trong `../../../docs/AI_TUTOR_RELEASE_QA_2026-12-14_VI.md`.

```bash
python3 -I -m unittest discover -s scripts/eval/tests -v                    # bộ công cụ, dữ liệu tổng hợp
mvn -o -q test -Dtest=EvalSnapshotServiceTest                                # hai route eval
mvn -o -q test -Deval.probes=true -Dtest=BaselineReproductionProbeTest      # probe tái hiện, ghi ra target/eval-probes/
```
