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

## Giai đoạn 3: sinh câu trả lời bám tài liệu (nhánh `fix/phase3-grounded-generation`)

| Lỗi | Sửa | Vị trí |
|---|---|---|
| H4: lần thử lại thay mất câu từ chối đúng | Worker 1 trả `[[NOT_IN_MATERIAL]]` thì dừng ngay, không thử lại. Câu hỏi thường được chuyển cho giáo viên; bài ghim nhận thông báo bận. Lần thử lại vì câu trả lời thiếu ý cũng được phép từ chối, và câu từ chối đó được giữ. | `CourseAnswerGenerationStageService` |
| H12: kiểm tra trùng từ ghi đè kết luận "không bao phủ" | Bỏ `topicInMaterial`. Bộ kiểm tra kết luận "không bao phủ" thì không giao câu trả lời. | như trên, `CourseAnswerPreparationService` |
| H13 và ngoại lệ cho bài ghim | Bài ghim không còn được bỏ qua kết luận "không bao phủ", và không bao giờ nhận lại câu đã bị đánh dấu. Khi không giao được bài, nó nhận thông báo bận thay vì bị chuyển giáo viên. | `cannotTeachFromMaterial` |
| H7: bộ kiểm tra lỗi mà vẫn cho qua | `GroundingVerdict` có ba trạng thái: `COVERED`, `NOT_COVERED`, `FAILED`. Lỗi provider, phản hồi không đọc được hoặc trống đều là `FAILED`. Được thử lại một lần; vẫn `FAILED` thì sinh viên nhận `GENERATION_BUSY` và câu trả lời không vào cache. Giao diện không phải sửa. | `CourseAnswerGenerationService.verifyGrounding` |
| H6: chỉ kiểm tra 3.000 ký tự đầu của bài, quiz và bài tập không được kiểm tra | `GroundingReview` kiểm tra toàn bộ bài, cắt thành từng phần tối đa 3.000 ký tự. Quiz của Worker 2 và bài tập viết riêng được kiểm tra chung trong một lượt: phần nào có câu bị đánh dấu thì bỏ cả phần đó; bài tập bị bỏ được thay bằng mẫu dựng từ bài đã kiểm tra. | `GroundingReview` |
| H6: `MaterialTermCheck` giữ lại câu tiếng Việt bị đánh dấu | Một câu bị đánh dấu chỉ được giữ khi mọi tên riêng trong câu đều có trong tài liệu và ít nhất một tên nằm ở phần tài liệu bộ kiểm tra không đọc. Câu không có tên riêng bị xoá. | `MaterialTermCheck` |
| H11: cache dùng lại câu trả lời chưa kiểm tra | Chỉ lưu câu trả lời đã qua kiểm tra (`storeVerifiedRagAnswer*`), kèm `groundingPolicy` là dấu vân tay của luật P0, prompt của bộ kiểm tra và số phiên bản chính sách. Chỉ dùng lại bản ghi có cùng dấu vân tay hoặc đã được senior duyệt. Tên cache Redis chứa dấu vân tay. Lượt trúng cache không bị lưu lại nữa. Bỏ mốc ngày `grounded-since`. | `CanonicalTutorAnswerCacheService`, `GroundingPromptRules.POLICY_FINGERPRINT` |
| Mô hình cố định | Worker 1, lần thử lại, quiz, deep study, bài tập và bộ kiểm tra không bao giờ gọi `openrouter/free` (cấu hình `llm.grounded-excluded-models`). Nếu mọi provider đều bị loại thì lệnh gọi báo lỗi, không dùng router. | `LlmProviderChain.withoutModels`, `OpenRouterChatService.generateGroundedUtility` |

**Ảnh hưởng khi triển khai (nhóm cần biết trước):**
- Cache gần như trống lúc đầu. Bản ghi cũ không có `groundingPolicy` nên không được dùng lại; chỉ bản senior đã duyệt còn hiệu lực.
- Mỗi lượt tốn thêm 1–2 lệnh gọi kiểm tra, mỗi lệnh khoảng 2.500–5.000 token. Số lệnh gọi trong `evalkit/budget.py`: frozen 5 (tối đa 21), e2e 9 (tối đa 26).
- Có thể tăng số câu hỏi bị chuyển giáo viên và số thông báo bận. Đó là cái giá của việc chặn khi chưa chắc. Cần đo trên tập đã gán nhãn: tỉ lệ trả lời trên câu có trong tài liệu, tỉ lệ thông báo bận.

**Còn để ngỏ (đo bằng eval trước khi sửa tiếp):**
- Câu bị đánh dấu mà bộ xoá không tìm thấy trong bài, do bộ kiểm tra chép sai 8 từ đầu: hiện chỉ ghi log `could not be located`, bài vẫn được giao.
- Tiêu đề "Học chuyên sâu" của Worker 3 chưa được kiểm tra. Bấm vào tiêu đề sẽ tạo một câu hỏi mới, và câu hỏi đó đi qua toàn bộ kiểm tra.
- Bài chấm (`work review`) không kiểm tra phần chấm, chỉ kiểm tra quiz đi kèm, và không được lưu cache.
- Tắt `rag.generation.grounding-check-enabled` thì không có gì được lưu cache.

**Test:**
- `GroundingReviewTest`: 4 trường hợp.
- `CourseAnswerGenerationStageServiceTest`: thêm 7 trường hợp, sửa 2 trường hợp đang khẳng định hành vi cũ.
- `CourseAnswerGenerationServiceTest`: thêm 3 trường hợp.
- `MaterialTermCheckTest`: viết lại.
- `LlmProviderChainTest`: thêm 2 trường hợp.
- `SemanticTutorAnswerCacheServiceTest`: thêm 3 trường hợp.
- Probe sau khi sửa: bộ kiểm tra lỗi cho kết quả `FAILED`; cả 5 câu bị đánh dấu trong `lexical-cross-check` đều bị xoá. Probe H12 đã bỏ vì hàm `topicInMaterial` không còn.
- Toàn bộ backend: 813 test, 0 lỗi, 3 bỏ qua (probe).

**Rollback:** revert commit của nhánh này. Không có migration. Trường `groundingPolicy` mới chỉ được ghi thêm; bản ghi cũ vẫn còn trong Mongo nhưng không được dùng lại.

## Kiểm thử thực tế trên local (2026-12-11, nhánh `fix/phase3-grounded-generation`)

Chạy trên stack Docker local: MongoDB offline, key provider cloud thật, một tài khoản sinh viên thử, `persist=false`. Năm câu hỏi: Servlet là gì (hai lần), Docker deploy, Microservices (PRJ301), Khóa ngoại (DBI202). Đây là thử thủ công, không phải eval có nhãn.

**Lỗi tìm thấy và đã sửa:**

| Lỗi | Hậu quả | Sửa | Vị trí |
|---|---|---|---|
| Mã trạng thái được tìm như chuỗi con: "Requested 4011" trong thông báo TPM của Groq khớp "401" | Provider bị coi là sai key và bị khoá 24 giờ | So khớp mã như một số nguyên vẹn | `LlmProviderChain.classifyFailure` |
| Lỗi mạng ("Network is unreachable") bị coi là `FATAL_REQUEST` | Chain dừng ở provider đầu, không thử provider khác (kể cả ollama local) | Lỗi mạng là `TRANSIENT` | như trên |
| `llm.prompt-chars-per-token` = 2 | Tài liệu bị cắt từ 7.982 xuống 3.006 ký tự, câu hỏi có trong tài liệu bị chuyển giáo viên | Đặt 3. Số đo thật từ log token: 3,37–4,17 ký tự/token (gpt-oss-120b, gpt-oss-20b, qwen3.8-27b, gemma3:4b) | `application.yml` |
| Khi prompt quá dài, tài liệu bị cắt trước luật định dạng | Như trên | Rút gọn RESPONSE FORMAT và STRICT COURSE RAG RULES (tối thiểu 400 ký tự) trước, rồi mới cắt tài liệu. Ghi log kích thước tài liệu trước và sau | `PromptTokenBudget.fitGrounded` |
| Bộ kiểm tra chỉ đọc 5.000 ký tự tài liệu, chọn theo số từ trùng | Với câu Servlet, bộ kiểm tra đọc toàn ghi chú JSPX/JSP, kết luận "không bao phủ" và câu hỏi bị chuyển giáo viên | Bộ kiểm tra đọc toàn bộ tài liệu Worker 1 đã đọc khi tài liệu ≤ 8.000 ký tự. Prompt kiểm tra lớn nhất khoảng 13.000 ký tự, vừa 5.000 token ở 3 ký tự/token | `GroundingReview.checkerMaterial`, `VERIFY_CONTEXT_CHARS` |
| Bộ xoá câu tách câu ở dấu "…" giữa câu | Xoá nửa đầu câu bị đánh dấu, để lại "cho trình duyệt." ở đầu bài | Chỉ tách câu khi sau dấu câu không phải chữ thường | `UnsupportedSentenceRemover` |

**Kết quả lượt cuối:**
- Docker deploy, Microservices: Worker 1 trả `[[NOT_IN_MATERIAL]]`, câu hỏi được chuyển giáo viên. Đúng. (Với `persist=false` không tạo bản ghi escalation; hành vi có từ trước.)
- Servlet là gì: giao bài về vòng đời, `web.xml` và ví dụ. Câu bị đánh dấu được xoá sạch, không còn mảnh câu. Câu định nghĩa mở đầu bị xoá vì tài liệu được truy xuất không chứa câu định nghĩa.
- Khóa ngoại: giao bài. Ví dụ MovieExec có `title`, `year` làm khóa ngoại là bịa, nhưng vẫn được giao (xem phần còn mở).
- Quiz và bài tập viết riêng thường bị bỏ; sinh viên nhận bài tập mẫu ("Ý chính của …: ____").

**Còn mở, nhóm cần quyết định:**
- Khi Groq hết TPM, lệnh kiểm tra (và đôi khi cả Worker 1) rơi xuống ollama `gemma3:4b`. Bộ kiểm tra 4B chép sai câu: 6/8, 7/8, 8/8 câu bị đánh dấu không tìm thấy trong bài, nên không xoá được gì và bài vẫn được giao. Lượt Worker 1 chạy trên gemma trả lời câu Servlet bằng nội dung JSP. Hai hướng: thêm `gemma3:4b` vào `LLM_GROUNDED_EXCLUDED_MODELS`, hoặc coi kết quả kiểm tra có quá nửa câu không tìm thấy là `FAILED` (thử lại một lần, rồi thông báo bận). Cả hai đều làm tăng số thông báo bận.
- Mỗi lượt hỏi tốn khoảng 20–25 nghìn token đầu vào qua 6–8 lệnh gọi. Với giới hạn 8.000 TPM mỗi mô hình mỗi key Groq, hỏi liên tục vài câu là chạm giới hạn. Cần kiểm tra provider và hạn mức trên production trước khi triển khai.
- Với câu "Servlet là gì", tài liệu truy xuất chủ yếu là ghi chú JSPX và câu trả lời senior về JSP. Đây là vấn đề xếp hạng truy xuất, nằm ngoài phạm vi giai đoạn 3.
- Code block không được kiểm tra từng câu (ví dụ `jakarta.servlet` trong khi tài liệu dùng `javax.servlet`).

**Provider trong `.env.deploy` (kiểm tra ngày 2026-12-11):**
- Chết: `nvidia/nemotron-3-super-120b-a12b` (410, ngừng từ 2026-10-03); cả 4 key OpenRouter (401); `nemotron-3-super-120b-a12b:free`, `llama-nemotron-embed-vl-1b-v2:free` và `llama-nemotron-rerank-vl-1b-v2:free` không còn trên OpenRouter.
- Còn sống: 5 key Groq, embedding NVIDIA `nemotron-3.5-embed-1b`, ollama. Key Cerebras còn sống nhưng backend không có provider Cerebras.
- `NVIDIA_NIM_MODELS` đổi thành `nemotron-3.5-super-vl-120b-a12b, nemotron-3.5-lightning-30b-a3b, nemotron-3-ultra-550b-a55b`. Hai model 3.5 mặc định dùng hết token cho phần suy nghĩ và trả nội dung rỗng; `NimChatModel` gửi `chat_template_kwargs.enable_thinking=false` cho các slot NVIDIA (langchain4j 0.32 không gửi được trường này, "/no_think" trong prompt không có tác dụng). Không dùng `z-ai/glm-5.3-flash`: khoảng 10 token/giây và vẫn suy nghĩ khi đã tắt.
- Sau khi đổi, ba câu hỏi liền nhau không còn lệnh gọi nào rơi xuống `gemma3:4b`: khi Groq hết TPM, `super-vl-120b` nhận phần còn lại (10/10 lệnh gọi thành công, 0,5–5 giây). Bộ kiểm tra chạy trên `super-vl-120b` vẫn bỏ sót một lược đồ bịa (`MovieStar(name, title, year, role)`).
- Railway cần cập nhật `NVIDIA_NIM_MODELS` tương tự; env production chưa được kiểm tra.

**Test:** thêm 6 test (mã trạng thái trong số lớn hơn, lỗi mạng, thứ tự cắt prompt ở 3 ký tự/token với 4 trường hợp, tài liệu của bộ kiểm tra, kích thước prompt kiểm tra, dấu "…"). Thêm `NimChatModelTest` (3 test). Toàn bộ backend: 832 test, 0 lỗi, 3 bỏ qua.

## Giai đoạn 3.1, WP A: kiểm chứng bám tài liệu fail-closed (2026-12-11)

Nhánh `fix/phase3-grounded-generation`, gốc `fc86d665`. Thay đổi **chưa commit**, chờ duyệt.

**Nguyên nhân gốc (đã tái hiện trước khi sửa; 5/5 test tái hiện thất bại trên code cũ):**

| Lỗ hổng | Vị trí cũ |
|---|---|
| Phản hồi cụt `{"covered": true, "unsupported": [` được đọc thành "bao phủ, không có câu sai" | `CourseAnswerGenerationService.salvageGroundingVerdict` (regex) |
| Thiếu `unsupported` hoặc sai kiểu được coi là danh sách rỗng | `parseGroundingVerdict` |
| Câu bị đánh dấu nhưng không tìm thấy trong bài chỉ được ghi log, bài vẫn được giao | `GroundingReview.reviewLesson` với `UnsupportedSentenceRemover` |
| Khớp từ (`MaterialTermCheck.stillUnsupported`) có thể giữ lại câu bộ kiểm tra đã đánh dấu | `GroundingReview.check` |
| Code block, bảng và tiêu đề không bao giờ bị xoá | `UnsupportedSentenceRemover` bỏ qua các dòng này |
| Prompt kiểm tra quá ngân sách bị cắt im lặng (cắt phần đầu, tức là tài liệu) | `PromptTokenBudget.fitChars` → `keepLesson`; cả `shrinkToReportedLimit` |
| Bài dài được cắt ở dòng trống, có thể cắt đôi code block | `GroundingReview.parts` |

**Thiết kế mới** (gói `harness/answer/grounding/verification`):
- `ContentSegmenter` và `SegmentedContent`: tách nội dung thành đơn vị có id C1..Cn do ứng dụng sinh, không cần gọi LLM. Mỗi câu là một đơn vị. Code block, công thức `$$` và mỗi dòng bảng là một đơn vị trọn vẹn. Dòng bảng được gửi kèm dòng tiêu đề. Mỗi câu quiz là một đơn vị; bài tập viết riêng là một đơn vị. Đơn vị bị loại được xoá theo id. Câu dẫn ("Ví dụ:") bị xoá theo khi mọi thứ nó dẫn đều bị xoá. Tiêu đề và tiêu đề bảng không còn nội dung cũng bị xoá. Không xoá gì thì giữ nguyên văn bản gốc.
- `EvidenceSnapshot`: tài liệu chia thành đoạn E1..Em (≤ 900 ký tự, không mất dòng nào), kèm SHA-256 rút gọn ghi vào trace.
- `GroundingVerdictParser` đọc nghiêm ngặt định dạng `{"covered":true,"units":{"C1":"S E2","C2":"U","C3":"N"}}`. Không có salvage hay regex. Bị từ chối khi: JSON không trọn vẹn, có chữ ngoài object, thiếu hoặc sai kiểu `covered`/`units`, kết quả sai định dạng, thiếu đơn vị, id trùng, id lạ, id bằng chứng không được đưa vào, hoặc "S" không dẫn bằng chứng.
- "N" (không khẳng định gì) chỉ được chấp nhận cho câu thường và bài tập. Code, công thức, dòng bảng và câu quiz phải là "S".
- `VerificationPrompt` và `GroundingPromptRules.VERIFIER_INSTRUCTIONS` (POLICY_REVISION 4, cache cũ hết hiệu lực). Tên bảng, cột, khoá, package và import phải khớp nguyên văn tài liệu (javax khác jakarta). Đơn vị suy ra từ một đơn vị U cũng là U. Câu nói "tài liệu không đề cập X" là N.
- `CourseAnswerGenerationService.verifyUnits` thử lại tối đa 1 lần. Vẫn không hợp lệ thì `GroundingReview` trả `CHECK_FAILED`: sinh viên nhận `GENERATION_BUSY`, không lưu cache.
- `GroundingReview` chia đơn vị thành các phần ≤ 3.000 ký tự và không bao giờ cắt đôi một đơn vị. Đơn vị dài hơn mức đó bị loại mà không gửi. Chỉ phần đầu được hỏi `covered`. Mỗi phần phải có verdict hợp lệ.
- `PromptTokenBudget`: prompt kiểm tra (có `VERIFIER_MARKER`) không bao giờ bị rút gọn; nếu quá ngân sách thì ném `PromptBudgetExceededException`, chain chuyển sang provider khác hoặc kết quả là FAILED.
- Đã xoá `MaterialTermCheck`, `UnsupportedSentenceRemover` và test của chúng.
- Stage service bỏ phần "Nguồn tài liệu đã dùng" của Worker 1 trước khi kiểm tra, vì phần này được dựng lại từ kết quả truy xuất.

**javax/jakarta:** tài liệu PRJ301 trong Mongo local có 1 tài liệu chứa `javax.servlet`, 0 tài liệu chứa `jakarta.servlet`. Prompt không yêu cầu hiện đại hoá. Code dùng `jakarta.*` khi tài liệu dùng `javax.*` giờ là U và bị xoá.

**Test (kết quả thật):**
- Mới:
  - `GroundingVerdictParserTest` (13)
  - `ContentSegmenterTest` (11)
  - `EvidenceSnapshotTest` (3)
  - `GroundingReviewTest` (26, chạy qua service thật và parser, chỉ giả lập phản hồi model; đủ 16 ca của §12)
  - `PromptTokenBudgetTest.aVerificationPromptIsNeverShortened`
- Sửa:
  - `CourseAnswerGenerationServiceTest`: `aVerdictCutOffByTheOutputLimitIsStillRead` được thay bằng `aVerdictCutOffByTheOutputLimitIsRejected`. Lý do: test cũ khẳng định hành vi fail-open, còn chính sách mới đòi verdict trọn vẹn.
  - `CourseAnswerGenerationStageServiceTest`, `CourseAnswerServiceTextbookTest`: dùng stub verdict theo id.
  - `BaselineReproductionProbeTest`: bỏ probe H6 vì `MaterialTermCheck` đã bị xoá; thêm probe `verification-overhead`.
- Toàn bộ backend: 867 test, 0 lỗi, 3 bỏ qua (probe). Sau kiểm tra bổ sung: 874 test, 0 lỗi, 3 bỏ qua.

**Kiểm tra bổ sung trước commit (đã duyệt WP A có điều kiện):**

| Ca biên | Kết quả trên code trước khi sửa | Xử lý |
|---|---|---|
| Câu có dữ kiện bị bộ kiểm tra gán "N" | Fail-open: câu vẫn được giao | "N" chỉ được chấp nhận khi đơn vị không chứa số, code inline hay tên dạng code (CamelCase, tên có dấu chấm, `_`, `#`). Số thứ tự và tiêu đề trong bài tập không tính. Câu thuần chữ bị gán sai "N" vẫn lọt: đây là giới hạn ngữ nghĩa của bộ kiểm tra |
| Câu kết luận ("Vì vậy", "Do đó", "Điều này", "Therefore"...) đứng ngay sau đơn vị bị xoá trong cùng đoạn | Fail-open: câu vẫn được giữ khi bộ kiểm tra cho là S | Câu này bị xoá theo, lan truyền theo chuỗi; dòng trống hoặc tiêu đề kết thúc đoạn |
| `PrivacySanitizer` che hai IP khác nhau thành cùng `[IP_ADDRESS]` | Fail-open: IP sai vẫn được giao | Giá trị bị che chỉ được giao khi xuất hiện nguyên văn trong tài liệu bộ kiểm tra đã đọc (`PrivacySanitizer.maskedValues`) |
| Đơn vị quá dài cho một lần kiểm tra | Đã đúng: bị loại mà không gửi; nội dung chỉ gồm một đơn vị như vậy thì `CHECK_FAILED` mà không gọi model | Thêm test |
| Khoá JSON trùng, thiếu đơn vị | Đã đúng | Đã có test |
| S dẫn bằng chứng có cùng thuật ngữ nhưng không chứng minh câu | Kiểm tra cấu trúc không phát hiện được (đây là lỗi ngữ nghĩa của bộ kiểm tra) | Đo bằng smoke test thật |
| Nội dung thêm sau kiểm tra | Tiêu đề "Học chuyên sâu" của Worker 3 chưa được kiểm tra. Các bước khác chỉ xoá chữ, đánh số tiêu đề, hoặc dựng mẫu từ bài đã kiểm tra | Để WP C §17 xử lý |

**Chi phí token (probe, tài liệu 8.000 ký tự):**

| Bài | Prompt kiểm tra phần đầu: cũ → mới | Phản hồi khi mọi đơn vị đều đúng: cũ → mới |
|---|---|---|
| 739 ký tự, 10 đơn vị | 9.932 → 10.783 ký tự | 36 → 147 ký tự |
| 1.849 ký tự, 25 đơn vị | 11.042 → 12.058 ký tự | 36 → 342 ký tự |
| 3.699 ký tự, 50 đơn vị, 2 phần | 12.193 → 13.078 ký tự | 36 → 498 ký tự |

Mỗi lần kiểm tra tốn thêm khoảng +280–340 token đầu vào và +40–155 token đầu ra. Số lệnh gọi trên đường bình thường không đổi. Chưa đo độ trễ thật vì chưa chạy API.

**Còn mở:**
- Chưa chạy với model thật. Model cần tuân định dạng mới; nếu không, tỉ lệ thông báo bận sẽ tăng. Cần ngân sách để chạy thử.
- Tiêu đề "Học chuyên sâu" (Worker 3) vẫn được thêm vào sau khi kiểm tra mà không được kiểm tra (WP C §17). Phần chấm của `work review` cũng vậy.
- Sau kiểm tra còn có các bước biến đổi định dạng: đánh số tiêu đề, `StudentVoiceFilter`, mẫu bài tập dựng từ bài đã kiểm tra.
- `PrivacySanitizer` che IP, email và số 12 chữ số ở cả tài liệu lẫn bài trong prompt kiểm tra, nên bộ kiểm tra không phân biệt được hai giá trị đã bị che.
- Khi ngữ cảnh lớn hơn 8.000 ký tự, `CheckerMaterialSelector` chọn và cắt đoạn (mỗi đoạn tối đa 1.800 ký tự). Đơn vị thiếu bằng chứng sẽ là U và bị xoá (fail-closed), không bị cho qua.
- Câu bị xuống dòng cứng giữa chừng thành hai đơn vị.
- **Yêu cầu bắt buộc cho WP B:** provenance bằng chứng từ lúc sinh đến lúc kiểm tra còn thiếu. Hệ thống chưa biết đoạn tài liệu nào Worker 1 thực sự nhận sau `fitPrompt` (hiện chỉ log số ký tự); bộ kiểm tra đọc toàn bộ tài liệu truy xuất. SHA-256 trong trace chỉ cho biết bộ kiểm tra đã đọc gì. Nó không chứng minh nội dung đúng hay trích dẫn hợp lệ.

**Rollback:** `git restore` các file đã sửa và `git restore` 4 file bị xoá; xoá 2 thư mục `grounding/verification` (main và test). Không có migration. POLICY_REVISION quay về 3 thì cache cũ dùng lại được.

**Bước tiếp theo:** nhóm duyệt WP A. Nếu được duyệt: commit và (khi được phép) push lên `fix/phase3-grounded-generation`, sau đó chạy thử thật ở local với ngân sách nhỏ được duyệt (5 câu như lần thử trước), rồi mới bắt đầu WP B.

## Giai đoạn 3.1, WP B: provenance bằng chứng và cache (2026-12-11)

Nhánh `fix/phase3-grounded-generation`, gốc `1d129b98` (WP A). Mỗi lát một commit cục bộ; chưa push.

**Quyết định của nhóm (2026-12-11):**
1. Bộ kiểm chứng vẫn đọc toàn bộ tài liệu truy xuất (như WP A). Phần tài liệu Worker 1 thực sự đọc (sau che dữ liệu riêng tư và cắt prompt) chỉ được ghi vào trace, kèm fingerprint. Trace đánh dấu đoạn bằng chứng Worker 1 không đọc và các đơn vị chỉ được chứng minh bằng những đoạn đó. Lý do: nếu bộ kiểm chứng chỉ đọc phần Worker 1 đã đọc, mỗi lần prompt bị cắt sẽ xoá thêm câu đúng.
2. Câu trả lời senior đã duyệt không được dùng lại khi tài liệu của môn đã đổi (nhóm chưa trả lời; áp dụng đề xuất an toàn).
3. Khi câu trả lời bị lược bớt (`PARTIAL`), sinh viên thấy một dòng nhỏ cuối bài và nút hỏi giảng viên sẵn có; không lộ câu nào bị xoá, mã C/E hay JSON của bộ kiểm chứng.
4. Việc phần hướng dẫn giảng dạy bị bỏ khi prompt bị cắt chuyển sang WP C §18 (xem dưới).

**Phát hiện đưa vào WP C §18:** sau bản sửa `5e0d4df4`, tài liệu không còn bị cắt (log local: 8.001, 8.006 và 7.997 ký tự giữ nguyên), nhưng prompt Worker 1 khoảng 34.000 ký tự bị cắt còn 15.000. Đo offline với 8.000 ký tự tài liệu: luật chống bịa (1.101 ký tự), luật RAG (3.688) và tài liệu được giữ; định dạng bài từ 4.355 còn khoảng 1.950; bị bỏ hẳn: ngôn ngữ (665), phong cách dạy (2.206), cá nhân hoá (2.809), điều chỉnh theo hội thoại (641), chiến lược giảng viên đã duyệt, bối cảnh học của sinh viên và trình bày dễ đọc (1.547). Riêng phần không phải tài liệu đã khoảng 17.300 ký tự, vượt 15.000, nên ngay cả khi tài liệu ít vẫn mất một phần cá nhân hoá. Chưa đo ảnh hưởng lên chất lượng bài giảng. Hướng sửa (giữ giới hạn 5.000 token, không thêm lệnh gọi): ưu tiên giữ phần ngắn và riêng cho từng sinh viên (ngôn ngữ, chiến lược giảng viên, bối cảnh học) trước các đoạn phong cách chung, và viết gọn phần hướng dẫn.

**B1. Tài liệu Worker 1 thực sự đọc:**
- `LlmProviderChain.Result` có thêm `prompt`: prompt provider trả lời thực sự nhận, kể cả sau khi bị cắt lại theo giới hạn provider báo về.
- `OpenRouterChatService` báo cho `GenerationObserver` sau mỗi lần sinh câu trả lời (`worker-1-answer`, `answer`, `answer-quality-fallback`). Observer lỗi thì chỉ ghi log, sinh viên vẫn nhận câu trả lời.
- `GenerationEvidenceLog` giữ, theo trace id (MDC), phần tài liệu trong prompt đã gửi (`PromptTokenBudget.materialBody`), cờ đã cắt và fingerprint. Chỉ giữ prompt có tài liệu, tối đa 4 lệnh gọi mỗi trace và 64 trace gần nhất. Mỗi lần ghi một sự kiện `generation-evidence` vào trace.
- `GroundingReview` (chỉ với bài chính) ghi thêm vào trace: các đoạn E mà không lệnh gọi viết bài nào đọc đủ, và các đơn vị chỉ được chứng minh bằng những đoạn đó. Không thay đổi nội dung giao cho sinh viên.
- So sánh theo từng dòng. Giá trị bị che (email, IP) được cắt ra và phần chữ quanh nó phải có trong tài liệu Worker 1 đã đọc; một dòng bị cắt giữa chừng thì đoạn chứa nó tính là chưa đọc.
- Fingerprint của tài liệu lúc sinh và của bằng chứng lúc kiểm chứng băm hai chuỗi khác nhau, không so sánh trực tiếp được. Cả hai chỉ cho biết đã đọc gì, không chứng minh nội dung đúng.
- Test: thêm 13 (`GenerationEvidenceTest` 6, `GenerationEvidenceLogTest` 3, `OpenRouterChatServiceTest` 2, `GroundingReviewTest` 2) và một khẳng định trong `LlmProviderChainTest`. Toàn bộ backend: 887 test, 0 lỗi, 3 bỏ qua (probe). Không gọi API thật.

**B2. Trích dẫn lấy từ bằng chứng bộ kiểm chứng đã dẫn:**
- Bằng chứng kiểm chứng được tách theo chunk truy xuất (`EvidenceSnapshot.ofBlocks`, `GroundingReview.checkerBlocks`): một đoạn E không bao giờ nằm vắt qua hai chunk. Ghi chú giảng viên đặt trước các chunk là một khối riêng; ngữ cảnh không dựng từ chunk vẫn là một khối như trước. Đo offline: prompt kiểm chứng dài thêm 0–42 ký tự (8 chunk × 1.000 ký tự: 10 → 16 đoạn, +42 ký tự).
- `GroundingReview` trả về các đoạn E mà bộ kiểm chứng dẫn cho những đơn vị **được giao** (không tính đơn vị bị xoá hay bị xoá theo), cho bài chính và cho quiz/bài tập được giữ, kèm fingerprint của từng lần kiểm chứng.
- `CitedChunks` đổi đoạn được dẫn thành chunk gốc bằng so khớp từng dòng; phần văn bản được cắt nguyên văn từ chunk. Dòng ngắn (dưới 20 ký tự, như `}`) không đủ để xác định chunk; văn bản không thuộc chunk nào (ghi chú nháp của giảng viên) không được trích dẫn.
- Câu trả lời đã qua kiểm chứng: mục "Nguồn tài liệu đã dùng", `sources` và `sourceEvidence` đều dựng từ chunk được dẫn (trang chính xác hay ước lượng, đoạn trích đã đối chiếu tài liệu vẫn do `CourseAnswerSourceService` tính). Không còn gọi `selectAnswerEvidenceChunks` cho câu trả lời này. Câu trả lời không qua kiểm chứng (chấm bài, hoặc tắt kiểm chứng) giữ cách cũ.
- `CourseRagAnswer.provenance` (nội bộ, `@JsonIgnore`) giữ 4 loại bằng chứng: chunk truy xuất, model và fingerprint tài liệu lúc viết bài, fingerprint bằng chứng lúc kiểm chứng, chunk được dẫn; cùng số đơn vị bị xoá và thời điểm kiểm chứng. B3 dùng nó để lưu cache.
- Bộ verdict giả trong test giờ dẫn đoạn có nhiều từ trùng với đơn vị nhất (trước đây luôn dẫn E1).
- Test: thêm 13 (`CitedChunksTest` 6, `GroundingReviewTest` 4, `CourseAnswerGenerationStageServiceTest` 2, `EvidenceSnapshotTest` 1). Toàn bộ backend: 900 test, 0 lỗi, 3 bỏ qua (probe). Không gọi API thật.
- Giới hạn: một chunk có thể chứa cả phần không liên quan (chunk gộp nhiều đoạn); trích dẫn khi đó dựa vào `focusedExcerpt` để chọn đoạn trích sát câu trả lời. Trích dẫn đúng chunk không chứng minh bộ kiểm chứng đánh giá đúng.

**B3. Cache chỉ dùng lại câu trả lời khi bằng chứng còn nguyên:**
- Câu trả lời chỉ được lưu cache khi có provenance của lần kiểm chứng (B2) và phiên bản của mọi tài liệu chứa chunk được dẫn. Phiên bản tài liệu là `contentHash@indexedAt` (`MaterialVersionService`), nên lập chỉ mục lại cũng tính là đổi, kể cả khi văn bản giữ nguyên. MongoDB lưu thêm `provenance` (chunk truy xuất, chunk được dẫn, model viết bài, các fingerprint, số đơn vị bị xoá, thời điểm kiểm chứng, phiên bản tài liệu, SHA-256 của nội dung đã lưu).
- Câu trả lời chưa được senior duyệt chỉ được dùng lại (khớp chính xác, khớp ngữ nghĩa sớm hay khớp ngữ nghĩa) khi có provenance, nội dung khớp mã băm lúc kiểm chứng, và mọi tài liệu được dẫn chưa đổi. Mục cũ không có provenance không còn được dùng lại; lần hỏi tiếp theo sẽ viết lại, kiểm chứng và ghi đè.
- Câu trả lời senior đã duyệt (quyết định 2): không dùng lại khi có `materialChangedAt`, và khi đã ghi phiên bản tài liệu thì cũng phải còn nguyên. Mục senior cũ chưa ghi phiên bản vẫn được dùng cho tới lần tài liệu của môn đổi kế tiếp. Khi senior duyệt, sửa hoặc giải quyết phản hồi, `materialChangedAt` được xoá và phiên bản được ghi lại theo tài liệu hiện tại.
- Lập chỉ mục xong (`CourseMaterialIndexExecutor`) hoặc xoá (`CourseMaterialIndexManagementService`) một tài liệu sẽ phát `CourseMaterialChangedEvent`. Cache khi nhận sự kiện: xoá bản Redis của môn; xoá câu trả lời chưa duyệt của môn trong MongoDB; đánh dấu `materialChangedAt` cho câu trả lời senior dẫn tài liệu đó hoặc chưa ghi phiên bản (không xoá). Lỗi ở bước này chỉ ghi log, việc lập chỉ mục vẫn thành công. Nếu lỡ mất sự kiện, mỗi lần trúng cache vẫn kiểm tra lại phiên bản.
- Redis lưu `CachedRagAnswer` (câu trả lời, phiên bản tài liệu, mã băm, cờ senior) dưới namespace mới (`-p1`), nên bản Redis cũ không bị đọc nhầm. Mỗi lần trúng Redis cũng kiểm tra như trúng MongoDB; không đạt thì xoá khỏi Redis.
- Trúng cache được giao nguyên văn, kèm `sources` và `sourceEvidence` đã lưu. `CourseAnswerPipelineService` không còn chèn bài tập, lọc giọng văn, đánh số lại tiêu đề hay chọn lại trích dẫn từ lần truy xuất hiện tại cho câu trả lời lấy từ cache. Trúng cache không được lưu lại.
- Mỗi lần trúng cache đọc metadata của các tài liệu được dẫn (một truy vấn MongoDB không lấy nội dung). Chưa đo độ trễ thêm.
- Test: thêm 28 (`SemanticTutorAnswerCacheServiceTest` 14, `MaterialVersionServiceTest` 6, `CourseMaterialIndexExecutorEventTest` 3, `TutorAnswerCacheSeniorServiceTest` 2, `CourseMaterialIndexManagementAuthorizationTest` 2, `CourseAnswerServiceTextbookTest` 1). Sửa 3 test cũ vốn dùng câu trả lời không có provenance. Toàn bộ backend: 928 test, 0 lỗi, 3 bỏ qua (probe). Không gọi API thật.
- Còn lại:
  - Luồng tri thức đã duyệt và ghi chú giảng viên vẫn gọi `evictRagAnswersForCourse`, xoá luôn cả câu trả lời senior của môn. Đây là hành vi có từ trước, chưa đổi.
  - Màn hình senior chưa hiển thị `materialChangedAt` (API đã trả về).
  - Tài liệu chưa từng được lập chỉ mục có phiên bản `-@-` nên không phát hiện được thay đổi qua phiên bản, chỉ qua sự kiện.

**B4. Trạng thái câu trả lời trong API và lịch sử chat:**
- Thêm `answerStatus` (tuỳ chọn) vào `AiQueryResponse`, `AiMessage` và `AiMessageInfo`, với các giá trị `VERIFIED`, `PARTIAL`, `INSUFFICIENT_MATERIAL`, `VERIFICATION_UNAVAILABLE`, `GENERATION_UNAVAILABLE`. Giá trị được đặt ngay tại chỗ quyết định kết quả, không suy ra từ chữ trong câu trả lời:
  - Bài qua kiểm chứng: `VERIFIED`, hoặc `PARTIAL` nếu bộ kiểm chứng đã xoá ít nhất một đơn vị (`removed > 0`, chỉ tính bài chính; quiz hay bài tập bị bỏ không tính).
  - Worker 1 từ chối (`[[NOT_IN_MATERIAL]]`), bộ kiểm chứng trả `NOT_COVERED`, hoặc không còn bài sau khi xoá: `INSUFFICIENT_MATERIAL`. Không có tài liệu nào được truy xuất: cũng `INSUFFICIENT_MATERIAL`.
  - Kiểm chứng thất bại sau lần thử lại (`CHECK_FAILED`): `VERIFICATION_UNAVAILABLE`.
  - Không viết được bài dùng được, hoặc lỗi bất ngờ: `GENERATION_UNAVAILABLE`.
  - Câu trả lời không kiểm chứng theo tài liệu (chấm bài làm, tắt kiểm chứng, chào hỏi, trả lời phạm vi, lộ trình học, chuyển thẳng cho giảng viên): `null`.
- Bài ghim (sinh viên chọn chương) mà tài liệu không đủ vẫn hiện thông báo bận như trước, nhưng trạng thái là `INSUFFICIENT_MATERIAL`, đúng với lý do thật.
- Câu trả lời lấy từ cache giữ trạng thái của lần kiểm chứng (`PARTIAL` khi provenance ghi số đơn vị bị xoá lớn hơn 0); câu trả lời senior đã duyệt là `VERIFIED`. Bản Redis lưu trạng thái trong JSON.
- Tin nhắn cũ không có `answerStatus` thì để `null`, không suy ra từ nội dung. Trích dẫn đã được lưu sẵn trong `sources` và `sourceEvidence` của `AiMessage`.
- `outcome` của `AiQueryResponse` (`ANSWERED`, `NEEDS_MENTOR`, `AI_UNAVAILABLE`) giữ nguyên và không lưu thêm: lịch sử đã có `questionEscalationId`, và trạng thái mới cho biết lý do.
- Test: thêm 7 (`SemanticTutorAnswerCacheServiceTest` 3, `AiConversationServiceUnderstandingCheckTest` 2, `CourseAnswerResultServiceTest` 2). Thêm khẳng định trạng thái vào 10 test có sẵn của bước sinh câu trả lời và 1 test của luồng trúng cache. Toàn bộ backend: 935 test, 0 lỗi, 3 bỏ qua (probe). Không gọi API thật.
- Chưa có test: hai dòng chuyển `answerStatus` trong `TutorQueryTurn` (vào phản hồi và vào lần lưu tin nhắn), vì chưa có test nào dựng được luồng này.

**B5. Web: trạng thái câu trả lời và mục "Kiểm chứng" trong trace:**
- Web đọc `answerStatus` từ phản hồi trực tiếp (`buildAnsweredTurn`) và từ lịch sử (`pairMessages`), qua `src/utils/answerStatus.js`. Giá trị lạ hoặc thiếu đều thành `null`.
- Bài `PARTIAL`: cuối bài có một dòng nhỏ "Một số ý không có trong tài liệu môn học nên đã được lược bỏ. Bạn có thể hỏi giảng viên nếu cần thêm.", và vẫn giữ nút "Gửi mentor xem xét" sẵn có. Không hiện câu bị xoá, mã C/E hay JSON của bộ kiểm chứng.
- `AnswerEvidence` (có hiện nguồn tham khảo không), `AnswerActionBar` (có hiện thanh "Gửi xem xét" khi tài liệu không đủ không) và `ChatMessageList` (lượt chưa soạn xong) quyết định theo trạng thái trước. Chỉ tin nhắn cũ không có trạng thái mới dùng lại cách dò chữ như trước.
- Trace drawer (chỉ admin) có thêm mục "Kiểm chứng", dựng từ các sự kiện đã ghi: kết quả bài chính (giao bài, tài liệu không đủ, không còn bài, kiểm chứng lỗi; số đơn vị bị bỏ và mã của chúng), tài liệu mô hình viết bài đã đọc, tài liệu bộ kiểm chứng đã đọc, rồi từng đơn vị với kết luận (có trong tài liệu, không có, không nêu dữ kiện) và các đoạn được dẫn. Output không đọc được thì ghi là không đọc được, không đoán. Quyền xem và thời gian lưu trace giữ nguyên.
- Backend: `GroundingReview` ghi thêm một sự kiện trace `grounding-outcome` (stage `VERIFY_GROUNDING`) cho bài chính, dạng `{"part":"lesson","outcome":...,"units":...,"removed":[...]}`.
- Test: backend thêm 2 (`GroundingReviewTest`); toàn bộ backend 937 test, 0 lỗi, 3 bỏ qua. Web thêm 10 (`AnswerStatus.test.jsx` 7, `GroundingCheckSection.test.jsx` 3); toàn bộ web: contract 231/231, unit 272/272; eslint sạch trên các file đã đổi; `vite build` thành công (ra thư mục tạm). Chưa xem giao diện trên trình duyệt thật.

**B6. Ứng dụng Flutter:**
- `AnswerStatus` (enum, `lib/shared/models/answer_status.dart`) được đọc vào `AiAnswer` (phản hồi trực tiếp) và `AiMessage` (lịch sử). Giá trị lạ hoặc thiếu thành `null`. Trạng thái được giữ qua `copyWith`, qua bước ghép phản hồi với tin nhắn của server, và qua bước phục hồi câu trả lời.
- `ChatBubble`: bài `PARTIAL` có một dòng nhỏ cùng nội dung như web ở cuối bài; nút "Gửi mentor xem xét" giữ nguyên. Có hiện nguồn và độ khớp hay không do trạng thái quyết định trước; tin nhắn cũ không có trạng thái vẫn dò chữ như trước.
- Test: thêm 5 (`chat_bubble_answer_status_test.dart`). Toàn bộ Flutter: 294 qua, 1 lỗi. Test lỗi là `ai_markdown_body_test.dart: horizontal rules do not paint black separator lines`, và nó cũng lỗi trên `HEAD` khi chưa có thay đổi B6 (đã chạy riêng trong một worktree tạm), nên là lỗi có từ trước. `dart analyze` trên các file đã đổi: 5 mục mức info, đều có từ trước. `flutter analyze` bị crash khi đọc thông điệp JSON qua LSP, nhiều khả năng do đường dẫn có ký tự tiếng Việt. `dart format`: không đổi file nào. Chưa chạy trên máy ảo hay thiết bị thật.

**WP B xong (2026-12-12).** Sáu commit cục bộ trên `fix/phase3-grounded-generation`, chưa push. Không gọi API thật, không đánh giá thật, chưa xem giao diện trên trình duyệt hay thiết bị.

## WP C (thứ tự worker, quiz, học chuyên sâu, token)

**C0. Hai lỗi tách đơn vị kiểm chứng, tìm ra từ trace `32217437…` (2026-12-12):**
- Bối cảnh: lượt "Tôi muốn tìm hiểu về Bài 4: Dùng JSP để hiển thị nội dung" chạy trên container build lúc 20:17 ngày 11/12, tức là code trước WP A (bộ kiểm chứng cũ trả về 8 chữ đầu của tối đa 8 câu, không kiểm tra code). Bài giao cho sinh viên mở đầu bằng "Nhờ cơ chế này, …" vì hai câu trước nó bị xoá. Chạy bộ tách câu của WP A offline trên đúng bài đó thấy hai lỗi vẫn còn:
  - `ContentSegmenter.lineOf` tách câu ở dấu `...` bên trong code inline: `` (`<%= ... %>`) `` thành hai đơn vị. Bỏ một mảnh sẽ giao "`<%= ..." (code bị cắt hở), hoặc đổi `<%! ... %>` thành `<%! %>`.
  - `SegmentedContent.continuations` chỉ nối câu mở đầu bằng từ nối ("Vì vậy", "Do đó", "nhờ đó"…). Câu chỉ ngược ("Nhờ cơ chế này, …", "Trong đoạn trên, …", "Nó …") vẫn ở lại khi câu nó chỉ tới bị xoá.
- Sửa:
  - `ContentSegmenter.sentences`: tìm điểm kết câu trên bản đã che nội dung code inline (cùng độ dài), rồi cắt bản gốc. Code inline mở bằng một dãy dấu backtick và đóng ở dãy cùng độ dài; dãy không đóng là chữ thường.
  - `SegmentedContent.BACK_REFERENCE`: đại từ chủ ngữ ("Nó", "Chúng", "It", "This"…), hoặc trước dấu phẩy đầu tiên có "này", "đó", "ấy", hoặc "<đoạn, ví dụ, bảng, mã, bước…> trên". Chữ "trên" đứng một mình ("chạy trên Tomcat") không tính. Câu như vậy bị xoá cùng câu ngay trước nó trong cùng đoạn. Nếu nó mở đầu một đoạn ngay sau một khối code, công thức hay bảng, nó bị xoá cùng khối đó.
  - `GroundingPromptRules.POLICY_REVISION` 4 → 5, để câu trả lời đã kiểm chứng theo cách tách cũ không được dùng lại từ cache.
- Test: `ContentSegmenterTest` thêm 3, `GroundingReviewTest` thêm 1 (bài JSP rút gọn: bỏ C1, C2 thì "Nhờ cơ chế này" cũng bị bỏ, hai gạch đầu dòng có `<%= ... %>` còn nguyên).
- Giới hạn: câu nhắc lại ví dụ bằng tên ("Khi người dùng truy cập `hello.jsp`, …") không có từ chỉ ngược nên vẫn phụ thuộc vào việc bộ kiểm chứng tự đánh U. Việc bộ kiểm chứng xoá nhầm câu có trong tài liệu (câu định nghĩa JSP trong trace này) phụ thuộc mô hình, phải đo ở WP D.

**Ngoài WP C, sửa theo yêu cầu (2026-12-12):**
- Trace không có sinh viên (`fcc0d751…`, `efb7ce51…`): một lượt `POST /api/ai/query` không có header `X-Trace-Id` bị ghi dưới hai ID ngẫu nhiên. `TutorQueryTurn.currentTraceId()` tạo một UUID mới cho log định tuyến (log này có sinh viên, môn, route). `TutorQueryService.resolveGenerationTraceId()` trả về chuỗi rỗng, nên `CourseAnswerPipelineService.answer()` tự tạo một UUID khác cho trace sinh câu trả lời. Lượt qua n8n không bị vì n8n gửi sẵn header. Trong Mongo cục bộ có 408 trace: 145 nối được với log định tuyến, 50 bị tách đôi kiểu này (35 trong ngày 11/12, phần lớn là lượt thử trực tiếp), 213 không có log định tuyến nào gần đó (chưa kiểm đến từ luồng nào).
  - Sửa: `RagTraceFilter` lưu ID đã chọn cho request vào một thuộc tính request, kèm hàm `traceIdOf`. Log định tuyến và trace sinh câu trả lời đều dùng ID đó, cũng là ID trả về trong header phản hồi. `ChatGenerationGate.bind` gắn trace ID cho cả request không phải của sinh viên; chỉ lượt của sinh viên mới được đăng ký để có thể dừng.
  - Test: `TutorQueryTraceIdTest` 4, `ChatGenerationGateTraceTest` 2. Chạy trên code cũ thì 4 test hỏng; trên bản sửa thì qua. Toàn bộ backend: 947 test, 0 lỗi, 3 bỏ qua.
- Bảng "Kiểm chứng" trong trace: mã đơn vị bị gãy thành "C1" / "2" vì mọi ô đều đặt `overflow-wrap: anywhere`. Cột mã và cột kết luận giờ không xuống dòng; mã đoạn dẫn chỉ xuống dòng sau dấu phẩy; trên màn hình ≤640px nhãn kết luận được xuống dòng. Đo bằng Chromium headless với dữ liệu trace `a23056ac…`: 42 mã đơn vị, không mã nào bị gãy ở 1440, 760 và 420 px. Hiện tượng drawer nhấp nháy mà người dùng báo chưa tái hiện được.
- Câu hỏi phạm vi ở đầu câu trả lời ("Bạn muốn hỏi về … phải không?", do `TutorQueryTurn.withClarification` chèn dưới dạng trích dẫn) trên web hiện như một đoạn trích tài liệu có nút copy. Web giờ hiện nó thành một ghi chú nhỏ có icon, không có nút copy, kèm dòng "Phần dưới đây giải thích theo hướng này…" khi có bài giảng (`src/utils/scopeNote.js`, `AiAnswer.jsx`; commit `bde778d6`, `18457fd6`). Chỉ trích dẫn mở đầu câu trả lời bị đổi. Không chạy test theo yêu cầu của người dùng; eslint sạch. Ứng dụng Flutter chưa đổi.

**Trạng thái (2026-12-12):** nhánh `fix/phase3-grounded-generation` đã push, HEAD `18457fd6`. WP C còn C1–C4; bàn giao chi tiết cho agent khác ở `scripts/eval/HANDOFF_WP_C.md`. Bước tiếp theo: C1, chạy Worker 2/3 sau khi bài giảng qua kiểm chứng.

### C1. Chạy hoạt động sau khi kiểm chứng bài giảng (2026-12-12)

- Nhánh `fix/phase3-grounded-generation`, gốc `1ab9df08`. Trước C1, `CourseAnswerWorkerPipeline.run()` gọi Worker 2 và 3 ngay khi Worker 1 trả về văn bản. `CourseAnswerGenerationStageService.generate()` mới thử viết lại và kiểm chứng sau đó. Bốn ca kiểm thử tái hiện được việc gọi worker trước khi biết bài sẽ bị loại hoặc được viết lại.
- `CourseAnswerGenerationStageService.generate()` gửi bản bài giảng cuối cùng đi kiểm chứng. Khi còn bài có đoạn giáo trình làm bằng chứng, `CourseAnswerWorkerPipeline.generateLessonActivities()` mới gửi phần nội dung đã giữ lại cho các worker được chọn. Quiz, chủ đề học sâu và bài tập bổ sung (nếu thiếu) có thể chạy song song. Cổng huỷ hiện có và thời gian còn lại từ mốc bắt đầu xử lý giới hạn việc khởi chạy và thử lại. Lời từ chối của Worker 1 kết thúc lượt ngay, kể cả ở lần viết lại.
- `LessonActivities.forTurn()` dùng chế độ dạy và các mục đã chọn trong `TeachingPlan`. Câu hỏi thông thường dùng Worker 1 và bước kiểm chứng. Bài có hướng dẫn vẫn chuẩn bị quiz và bài tập theo mức hỗ trợ. Lượt ôn sau câu sai có một câu hỏi dễ hơn. Lượt chấm bài giữ phần nhận xét và kiểm chứng riêng quiz ôn lại dựa trên đề nộp cùng giáo trình.
- `GroundingReview.reviewSupplement()` kiểm chứng nội dung bổ sung và gộp các đoạn được dẫn vào provenance. Chủ đề học tiếp cần có bằng chứng cụ thể. Khi không có kết quả kiểm chứng hợp lệ, phần bổ sung từ model bị bỏ và bài đã đạt vẫn được giao. `POLICY_REVISION` tăng từ 5 lên 6 để làm mới cache tự động đã kiểm chứng theo chính sách cũ.
- Kết quả offline bằng JDK 17 và provider giả: toàn bộ backend 953 ca, 950 qua, 3 probe opt-in bỏ qua. Web qua 35 ca hợp đồng và 4 ca thành phần cho quiz và bài tập. Flutter qua 33 ca đọc và hiển thị quiz, bài tập và hành động học tiếp. Bộ test đầu tiên trong sandbox gặp giới hạn Java agent và cổng localhost. Kết quả trên lấy từ lần chạy ngoài sandbox bằng Maven offline và các test hiện có của client.
- Chưa có số đo token hoặc độ trễ với model thật. Phần giải thích trong lượt chấm bài vẫn cần kiểm chứng riêng ở C3. C2 sẽ đối chiếu cấu trúc của từng câu quiz và giữ các câu đạt khi một câu khác bị loại.
