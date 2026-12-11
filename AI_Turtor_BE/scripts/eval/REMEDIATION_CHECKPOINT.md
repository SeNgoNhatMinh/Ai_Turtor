# Checkpoint sửa lỗi bịa

## Giai đoạn 1: đánh giá và đo nền

- **Nhánh:** `eval/phase1-candidates`, tách từ `main` `ef12181a` (bằng `origin/main` lúc 2026-12-11).
- **Phạm vi:** chưa sửa hành vi sinh câu trả lời. Mọi số đo bên dưới là probe chạy offline, không gọi model nào.

Bằng chứng được tái hiện bằng `BaselineReproductionProbeTest`:
- Test này tắt mặc định. Cách chạy: `mvn -o -q test -Deval.probes=true -Dtest=BaselineReproductionProbeTest`.
- Kết quả ghi ra `target/eval-probes/*.tsv`.

## Các giả thuyết đã kiểm tra

| # | Kết luận | Vị trí (main `ef12181a`) | Bằng chứng | Ảnh hưởng tới sinh viên |
|---|---|---|---|---|
| H1 | **Đúng** | `application.yml:143-145`; `OpenRouterChatService.fitPrompt` L583-592, gọi ở L236 (Worker 1) và L363 (mọi lệnh gọi khác) | Một mức 5.000 token (≈10.000 ký tự, theo `PromptTokenBudget` tính 2 ký tự/token) áp cho **mọi** provider. Lý do ghi trong comment là giới hạn 8.000 TPM của Groq. | Model nào cũng bị cắt prompt như nhau, kể cả model có context lớn |
| H2 | **Đúng** | `CourseAnswerGenerationStageService.buildPrompt` L634-772; `VietnameseOutputEnforcer.wrapPrompt` L52-60 | Prompt Worker 1 dài 22.449–29.429 ký tự. Phần chỉ dẫn đứng trước tài liệu dài 13.796–14.750 ký tự. | Xem H3 |
| H3 | **Đúng, và nặng hơn đã báo** | `PromptTokenBudget.keepLesson` L123-148 | Xem bảng ngay dưới. Lần đo trước (599 ký tự) chưa tính hậu tố `MANDATORY VIETNAMESE OUTPUT` được nối sau câu hỏi. | Ở mức tài liệu mặc định, model **không còn nhận được luật chống bịa nào** |
| H4 | **Đúng** | `generate` L103-136 (kích hoạt), L139-147 (gọi lại), L161-162 (thay câu trả lời) | Câu trả lời đầu là `[[NOT_IN_MATERIAL]]` và context từ 1.500 ký tự trở lên ⇒ gọi lại với `recoveryPrompt`. Nếu lần gọi lại cho ra một bài giảng thì bài này **thay** cho lời từ chối. | Lời từ chối hợp lệ bị đổi thành câu trả lời |
| H5 | **Đúng** | `CourseAnswerResultService.validateGrounding` L17-31 | Chỉ chặn khi không có chunk nào. Việc "đủ hay không" phó mặc cho luật MATERIAL COVERAGE trong prompt, mà luật này có thể đã bị cắt (H3). | Không có cổng kiểm tra trước khi sinh câu trả lời |
| H6 | **Đúng** | `MaterialTermCheck.stillUnsupported` L59-66; `verifyGrounding` L232-233, L267; phần nối thêm L262-295 | (a) Câu sai tiếng Việt "Mỗi servlet được tạo mới cho từng request" **không bị xoá**, vì chỉ câu có thuật ngữ Latin viết hoa/số/gạch dưới mới bị xoá. (b) Bộ kiểm tra chỉ đọc 3.000 ký tự đầu của câu trả lời và 5.000 ký tự tài liệu, trong khi Worker 1 nhận tới 8.000. Bộ kiểm tra chỉ trả 8 chữ đầu của mỗi câu, tối đa 8 câu. (c) Quiz (Worker 2), "Học chuyên sâu" (Worker 3) và bài tập có hướng dẫn (`writeGuidedPractice` L276) được nối **sau** bước kiểm tra, nên không bao giờ được kiểm. | Ý bịa bằng tiếng Việt, phần cuối của câu trả lời dài, quiz và bài tập đều đến tay sinh viên mà không qua kiểm tra |
| H7 | **Đúng** | `verifyGrounding` L272-277; `GroundingVerdict.unchecked` L226-228; `parseGroundingVerdict` | Provider ném lỗi ⇒ `covered=true, unsupported=0`. Câu trả lời không đọc được ⇒ cũng vậy. | Khi bộ kiểm tra lỗi, câu trả lời vẫn được gửi **và được lưu cache** như đã kiểm |
| H8 | **Đúng một phần, cần số liệu** | `OpenRouterChatService.generateWorker1Answer` L225-250 (`generatePreferringModels`); `AiWorkerTraceService` L66 | Worker 1 ưu tiên danh sách model riêng, rồi tới cả chuỗi provider (tối đa 8 lần thử). Bộ kiểm tra, scope gate và quiz dùng `generateUtility`, tức cả chuỗi. Trace chỉ ghi `active-provider-chain`; model thật chỉ có trong log ứng dụng. | Không biết model nào đã viết câu trả lời nào |
| H9 | **Đúng (theo đọc code), cần đo** | Các chỗ gọi LLM: `LlmIntentClassifierService`, `StudentQuestionNormalizationService`, `CourseScopeGateService` (+ recheck), `CourseRetrievalQueryService`, Worker 1, sửa dấu tiếng Việt (có điều kiện), Worker 2 (≤3 lần), Worker 3 (≤3 lần), bộ kiểm tra, gọi lại khi từ chối (có điều kiện), viết bài tập (có điều kiện) | Đường thường khoảng 8 lần gọi logic, tối đa khoảng 16; mỗi lần ≤8 lần thử provider | Tốn TPM; độ trễ cao |
| H10 | **Đúng** | `CanonicalTutorAnswerCacheService` L44-45, L59-72 | Ngày `grounded-since` và khoá `tutor-answer-exact-v2` đều đổi bằng tay. Nếu ngày không đọc được thì hàm trả `true` (cho qua). | Sửa prompt hay chính sách mà quên đổi ngày thì cache cũ vẫn được dùng |
| H11 | **Đúng** | `ragKey` L637-640; lưu cache ở stage L313-317; `CourseAnswerPipelineService.findCachedAnswer` L112-165 (lưu lại ở L161) | Khoá cache không có phiên bản tài liệu, prompt, model hay chính sách. Câu trả lời được lưu kể cả khi bộ kiểm tra lỗi. Lần trúng cache không kiểm lại, lại còn được lưu lại. Trúng theo ngữ nghĩa ở ngưỡng 0,90/0,92. | Câu trả lời chưa kiểm, hoặc dựa trên tài liệu cũ, vẫn được phát lại |
| H12 | **Đúng** | `CourseAnswerPreparationService.topicInMaterial` L391-399, dùng ở stage L225-230 với cả `question` và `retrievalQuestion` | Probe: "Docker deploy web app thế nào" → `true`; "microservices có ưu điểm gì so với web app" → `true`. Cả hai đều giữ câu trả lời mà bộ kiểm tra đã kết luận "not covered". | Câu trả lời ngoài tài liệu lọt qua nhờ trùng từ |
| H13 | **Đúng, kèm một lỗi mới** | `pinnedLesson` L563-569; L182-190; L230; L243-247 | Với LESSON_TEACH và context ≥400 ký tự: (a) lời từ chối bị đổi thành câu trả lời đầu hoặc thông báo bận, không bao giờ chuyển giáo viên; (b) bộ kiểm tra nói not covered cũng không chuyển; (c) **mới:** nếu xoá các câu không được hỗ trợ làm câu trả lời không còn phần dạy, thì câu trả lời **gốc, còn nguyên các câu đó**, được gửi đi. | Bài học được ghim không bao giờ từ chối, và có thể gửi cả câu đã bị bắt là bịa |
| H14 | **Đúng** | `recoveryPrompt` L397-410 | Prompt ghi "Deterministic retrieval and grounding checks already verified…", trong khi bước kiểm tra grounding chạy **sau** khi sinh câu trả lời | Ép model trả lời bằng một khẳng định sai |
| H15 | **Đúng (theo đọc code), cần đo recall@k** | `CourseRetrievalCandidateService` L77-81 (hết giờ ⇒ danh sách rỗng), L95 (`rank(query.focus())`); `TextbookChunkAlignment.alignmentScore` L275-292; `CourseRetrievalMergeService` L88 (điểm cố định 0,99) | Trọng số trùng từ (×3, tiêu đề ×6, lời gọi hàm ×8) lấn át điểm vector (tối đa +1) | Cần chạy chế độ `retrieval` để tách lỗi tìm sai tài liệu khỏi lỗi bịa |
| H16 | **Đúng** | `AiConversationService.buildRecentTutorContext` L346-347 | 6 tin gần nhất × 500 ký tự. Câu trả lời cũ của tutor được đưa lại vào prompt mà không qua kiểm tra; chưa có trạng thái hội thoại có cấu trúc. | Một lần bịa có thể kéo theo các lần sau. Để giai đoạn 4, khi có số liệu. |

**Chi tiết H3** (`target/eval-probes/prompt-budget.tsv`, EXPLAIN_CONCEPT, không có lịch sử; LESSON_TEACH và trường hợp có lịch sử cho kết quả giống hệt):

| Tài liệu (ký tự) | Prompt | Chỉ dẫn còn lại / 14.270 | `[[NOT_IN_MATERIAL]]` | "outside knowledge" | "fill the gap" | RESPONSE FORMAT |
|---|---|---|---|---|---|---|
| 2.000 | 22.449 | 4.563 | còn | còn | còn | **mất** |
| 4.000 | 24.449 | 2.563 | còn | còn | **mất** | **mất** |
| 6.000 | 26.449 | 563 | còn | **mất** | **mất** | **mất** |
| 8.000 (mặc định) | 28.449 | **0** | **mất** | **mất** | **mất** | **mất** |

Lưu ý: tài liệu trong probe là văn bản tổng hợp, nên độ dài context thật của từng lượt cần lấy từ chế độ `retrieval` (`context_chars`).

## Phát hiện mới

- **N1. Hai chỉ dẫn mâu thuẫn nhau.**
  - `CourseAnswerPromptSections` L29 bảo model "say the material is not enough", còn MATERIAL COVERAGE bảo trả `[[NOT_IN_MATERIAL]]`.
  - Lời từ chối viết bằng văn xuôi không được `isInsufficientMaterialAnswer` nhận ra, vì hàm này chỉ tìm marker.
- **N2. Các chỉ số đánh giá hiện có không dùng được để đo chuyện bịa.**
  - `ExpertEvaluationService.scoreAnswer` L241-252 coi là "hallucinated" khi *chuyển giáo viên*, *hoặc* confidence < 0,4, *hoặc* trùng từ < 15%. Như vậy một lần từ chối đúng cũng bị tính là bịa.
  - `HarnessReplayVerdict.decide` chấm "BETTER" khi câu trả lời dài từ 40 ký tự và không chuyển giáo viên, tức là thưởng cho việc trả lời.
  - Không nên dùng hai chỉ số này để đánh giá việc sửa lỗi.
- **N3. Không ghép được trace với request.**
  - Worker event dùng `aiTraceId` tạo mới (`CourseAnswerPipelineService` L67), không phải `X-Trace-Id` mà `harness_logs` dùng (`TutorQueryTurn` L205-213).
  - Worker event cũng không có `conversationId`. Vì vậy trang `/admin/ai-traces` không ghép được ngữ cảnh, và bộ xuất phải ghép theo thời gian.
- **N4. Streaming đã bỏ.** Frontend và mobile không còn chỗ nào nhận stream. Backend vẫn còn endpoint và cờ (mặc định tắt). Không thuộc phạm vi đợt này.
- **N5. `harness_replay_cases` chỉ có ca LOW_EVAL.** `HarnessCaseService.captureAnswer` không có chỗ nào gọi.
- **N6. Câu `GoldQa` đã INDEXED bị "nhiễm" khi dùng để đánh giá.** `approvedAnswer` đã được index vào RAG, nên hệ thống trả lời được từ chính đáp án đó. Bộ xuất gắn thẻ `gold_indexed` cho các câu này.

## Đã làm

| File | Vai trò |
|---|---|
| `src/main/java/com/ragapi/harness/eval/EvalSnapshotService.java` | Hai điểm nối để đánh giá, dùng lại `prepare()` và `generate()` của production. Bean **chỉ tồn tại khi** `app.eval.endpoints.enabled=true`. |
| `src/main/java/com/ragapi/controller/AdminEvalController.java` | `POST /api/admin/eval/retrieval` và `/frozen-answer`. Cần quyền ADMIN, và route không tồn tại khi cờ tắt. |
| `src/main/resources/application.yml` | `app.eval.endpoints.enabled: ${APP_EVAL_ENDPOINTS_ENABLED:false}` |
| `src/test/.../harness/eval/EvalSnapshotServiceTest.java` | 4 test: điều kiện bật, thứ tự xếp hạng, không đụng cache, kiểm tra đầu vào |
| `src/test/.../orchestration/BaselineReproductionProbeTest.java` | Probe tái hiện H3, H6, H7, H12. Tắt mặc định. |
| `scripts/eval/export_traces.js` | Xuất dữ liệu chỉ đọc bằng mongosh, bỏ qua holdout |
| `scripts/eval/build_candidates.py` | Ẩn danh, gắn thẻ, chọn khoảng 60 ca, sinh hồ sơ review và bảng nhãn |
| `scripts/eval/run_eval.py`, `scripts/eval/evalkit/*` | Runner có giới hạn: 4 chế độ, ngân sách, chạy lại được, xử lý 429, giới hạn host, chỉ số và bảo vệ holdout |
| `scripts/eval/tests/test_evalkit.py` | 13 test với dữ liệu tổng hợp và một backend HTTP giả |
| `scripts/eval/README.md`, `LABELING_GUIDE.md`, `budget.example.json` | Cách chạy, hướng dẫn gán nhãn, mẫu ngân sách |
| `.gitignore` | Thêm `eval-data/` |

Các bước kiểm tra đã chạy:
- **Kiểm thử:** toàn bộ test backend (JDK 17), bộ test Python và các probe. Kết quả ở phần báo cáo.
- **Bộ xuất:** đã chạy thử bằng node, với một bản giả lập `db` chứa dữ liệu tổng hợp, vì máy không có mongosh hay docker. Chưa chạy trên Mongo thật.

## Bị chặn và cần nhóm quyết định

1. **Quyền đọc dữ liệu thật.** Chưa có ca ứng viên thật vì chưa được phép đọc chat hay trace. Nhóm cần làm một trong hai việc:
   - Tự chạy `export_traces.js` và `build_candidates.py` trên máy mình.
   - Hoặc cho phép agent chạy hai script đó trên một nguồn cụ thể, kèm URI chỉ đọc.
2. **Gán nhãn và tách holdout** theo `LABELING_GUIDE.md`.
3. **Ngân sách API** đã ký duyệt (`eval-data/budget.approved.json`), và một backend local hoặc staging để chạy.
4. **Hai route eval.** Đây là thay đổi production duy nhất trong giai đoạn này, mặc định tắt. Nhóm cần đồng ý giữ, hoặc yêu cầu bỏ.

## Bước tiếp theo

Khi nhóm đã gửi nhãn dev và ngân sách, agent sẽ chạy đo nền theo thứ tự: `observed` (miễn phí), `retrieval`, `frozen`, rồi `e2e`. Sau đó agent tính chỉ số và báo cáo số nền, rồi **dừng** để nhóm duyệt trước khi sang giai đoạn 2.

## Giai đoạn 2: ngân sách token và giữ nguyên luật chống bịa (nhánh `fix/phase2-prompt-integrity`)

| Thay đổi | Vị trí | Ghi chú |
|---|---|---|
| Khối luật P0 gọn (≈1.300 ký tự) dùng chung | `util/GroundingPromptRules` | Thay khối MATERIAL COVERAGE cũ. Thêm hai điều: trả lời một phần thì phải nói rõ phần nào thiếu; và quiz, bài tập, mẹo học cũng phải lấy từ tài liệu. |
| Bỏ chỉ dẫn mâu thuẫn (N1) | `CourseAnswerPromptSections` | Bỏ câu "say the material is not enough" ở cả khối đầy đủ lẫn khối rút gọn cho Ollama. Câu "Only say…" đổi thành "Reply [[NOT_IN_MATERIAL]] only when…". Hai luật P0 chuyển lên khối P0. |
| Cắt prompt theo mức ưu tiên | `PromptTokenBudget.fitGrounded` | Thứ tự cắt: ghi chú sư phạm → bỏ khối phong cách dạy (P3) → tài liệu xuống sàn 3.000 ký tự → khối định dạng và luật RAG chi tiết (P1) → tài liệu xuống tối thiểu 600 ký tự → nếu vẫn không vừa thì `PromptBudgetExceededException`, sinh viên nhận thông báo bận. Prompt không có khối P0 vẫn đi theo đường cũ. |
| Provider báo "too large" | `shrinkToReportedLimit` | Không còn cắt được P0. Prompt được giữ nguyên và chuỗi provider chuyển sang provider kế tiếp. |
| Sửa câu RECOVERY nói sai | `recoveryPrompt` | Bỏ câu "checks already verified". Khi tài liệu không dạy điều được hỏi, câu mới vẫn cho phép trả `[[NOT_IN_MATERIAL]]`. |
| Ghi số token thật của provider | `OpenRouterChatService.generateWithUsage` | Dòng log `LLM token usage: provider, model, inputTokens, outputTokens, promptChars`. Runner đọc dòng này để tính token mỗi lượt. |
| Tỉ lệ ký tự/token cấu hình được | `llm.prompt-chars-per-token` (mặc định 2) | Chỉ nâng sau khi đã đo được `promptChars / inputTokens` từ log. |

Không đổi: giới hạn 5.000 token đầu vào, chuỗi provider, thứ tự gọi các worker, cache.

Số đo (probe, mức mặc định 5.000 token = 10.000 ký tự):
- Ở mọi độ dài tài liệu từ 2.000 đến 8.000 ký tự, cả hai chế độ, có hoặc không có lịch sử: **khối P0, câu hỏi và hậu tố tiếng Việt đều còn nguyên**.
- Tài liệu từ 4.000 ký tự trở lên bị cắt về 3.000 ký tự.

Đổi lại:
- Với tỉ lệ 2 ký tự/token, Worker 1 chỉ đọc khoảng 3.000 ký tự tài liệu, thay vì 8.000 ký tự không kèm luật như trước.
- Các khối phong cách dạy bị bỏ khi prompt dài.
- Muốn có lại phần này thì phải hiệu chỉnh tỉ lệ ký tự/token bằng log usage, không được nâng `max-input-tokens`.

Test:
- `WorkerOnePromptIntegrityTest`: 8 trường hợp.
- `PromptTokenBudgetTest`: thêm 3 trường hợp.
- Bộ Python: thêm test đọc log token.
- Toàn bộ backend: 802 test, 0 lỗi.

**Rollback:** revert commit của nhánh này. Không có migration dữ liệu.
