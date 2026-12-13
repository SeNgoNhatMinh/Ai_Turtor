# Turn pipeline W2 → W1 → W3: audit và kế hoạch

Baseline: nhánh `fix/phase3-grounded-generation`, HEAD `4162c4a4` (đi trước remote 1 commit,
chưa push). Không có thay đổi tracked nào khi bắt đầu. Đường dẫn dưới đây tính từ `AI_Turtor_BE/`.

## Đường đi thật của một câu hỏi (trước thay đổi)

`TutorController` → n8n → `TutorQueryTurn.prepareQuestion` (intent, session, remediation) →
`TutorQueryTurn.chooseAnswer` (learner context, strategy Thompson sampling, nhánh shared/
personalized) → `CourseAnswerService` (8 chỗ dựng `CourseAnswerRequest`) → retrieval →
`CourseAnswerGenerationStageService.generate` → `CourseAnswerWorkerPipeline` (W1 viết, retry
khôi phục, rồi song song W2 quiz / W3 tiêu đề học sâu / bài tập) → `GroundingReview` (kiểm bài
và phần bổ sung) → ghép bài → `CanonicalTutorAnswerCacheService` → HTTP response.
Model: `OpenRouterCourseAnswerModelAdapter` → `OpenRouterChatService` → `LlmProviderChain`.

## Phát hiện đã kiểm chứng trên code

| # | Vấn đề | Vị trí |
|---|---|---|
| 1 | Prompt rút gọn cho provider này bị mang sang provider kế tiếp | `service/llm/LlmProviderChain.java:199` (`activePrompt`), `:246` |
| 2 | Fit chạy một lần trước chuỗi provider, theo ký tự (int chars/token = 3), không theo tokenizer | `OpenRouterChatService.java:124`, `:678 fitPrompt` |
| 3 | Mọi vai trò cùng `maxTokens = llm.max-output-tokens` (2048) | `OpenRouterChatService.java:521`, `:530` |
| 4 | jtokkit 1.0.0 (transitive) chỉ có `cl100k_base`, không có `o200k_base` cho gpt-oss | jar trong `~/.m2` |
| 5 | Chờ local fallback cố định 6 giờ | `CourseAnswerWorkerPipeline.java:38 LOCAL_FALLBACK_WAIT` |
| 6 | "TEACH FIRST, ALWAYS" áp cho cả bài tập/quiz/gợi ý | `CourseAnswerWorkerPipeline.java:98`, `CourseAnswerPromptSections.java:308`, `CourseAnswerGenerationStageService.requiresExplanationFirst` |
| 7 | Worker được dặn tạo "new example values" nhưng verifier chỉ chấp nhận ví dụ giữ nguyên từ tài liệu | `CourseAnswerWorkerPipeline.java:77` vs `util/GroundingPromptRules.java:59` |
| 8 | Cổng shared answer không xét misconception/pending item | `routing/TutorQueryTurn.java:1193 isSharedStandaloneQuestion` |
| 9 | Không có trạng thái lượt học (pending item, lỗi vừa sai, version); quiz luôn chạy cùng bài | `TutorQueryTurn`, `LessonActivities.forTurn` |
| 10 | Streaming (khi bật) đẩy token nháp W1 trước khi verify; chưa client nào subscribe `/ai/answer-stream/{traceId}` | `OpenRouterChatService.withAnswerStream`, `service/chat/AnswerStreamHub.java` |
| 11 | Quota: `groq-1..3` dùng chung một `GROQ_API_KEY`; không có sổ quota theo nhóm | `LlmProviderAdminService.discoverSlots`, `application.yml llm.groq` |

## Kế hoạch (đang triển khai, sau cờ `tutor.turn-pipeline.enabled`, mặc định `false`)

1. **Hợp đồng chung** (commit đầu): `harness/turn` (`TutorAction`, `TurnPlan`, `PendingItem`,
   `ObservedError`, `TutorTurnPipelineSettings`), `harness/context` (`ContextPack`,
   `ContextUnit`, `ContextCompiler`, `PromptSource`, `PromptBudget`, `CompiledPrompt`,
   `ContextOverflowException`), `harness/gateway` (`LlmCall`, `LlmReply`, `LlmRole`,
   `CompletionBudgets`, `CourseAnswerModelGateway.call`).
2. **A – ngữ cảnh/ngân sách/provider**: đếm token theo model (o200k cho gpt-oss, còn lại ước
   lượng có nhãn), provider profile (input app, context window, completion, TPM/RPM), render
   lại từ nguồn bất biến ở mỗi lượt thử provider, ngân sách completion theo vai trò, quota group
   cấu hình được (mặc định coi là dùng chung), giữ chỗ cho writer + review trước khi viết,
   429 có giới hạn, telemetry mỗi lần gọi.
3. **B – trạng thái/hành động**: planner theo luật (W2) chọn action, trạng thái lượt học có
   version + idempotency theo `turnId`, pending item gắn đúng tin nhắn, cổng shared/cache theo
   trạng thái, metadata strategy 4 trạng thái.
4. **C – pipeline/verify**: W1 viết theo action (HINT/CHECK_ATTEMPT không bị ép dạy trước),
   tối đa một câu probe ngắn kiểm cùng bài, quiz dài chỉ khi yêu cầu, sửa tối đa một lần và
   kiểm lại, deadline cấu hình được, chỉ phát bài đã kiểm qua HTTP response (không stream nháp;
   sự kiện tiến độ qua SSE đã bỏ cùng `AnswerStreamHub` theo yêu cầu của người dùng),
   ví dụ chỉ lấy từ tài liệu, chủ đề học sâu lấy từ danh mục chương.
5. **Tích hợp**: `TutorQueryTurn` gọi planner, truyền `TurnPlan` vào request, cập nhật trạng
   thái sau khi lưu tin nhắn; chạy toàn bộ test offline.

Không gọi model thật, không push, không restart môi trường đang chạy.

## Trạng thái sau triển khai (2026-12-13, commit tích hợp ngay sau `993c1466`)

Mỗi dòng ghi phát hiện (theo bảng trên và theo danh sách lịch sử trong yêu cầu) và cách xử lý
trên đường mới (cờ bật). Đường cũ (cờ tắt) giữ nguyên hành vi trước, trừ mục 10 và mục 13.

| Phát hiện | Xử lý | Ở đâu |
|---|---|---|
| 1. Prompt đã cắt mang sang provider sau | Mỗi lần thử provider render lại từ `PromptSource` bất biến theo profile của provider đó | `service/llm/SourceGeneration.render` |
| 2. Ước lượng ký tự, hệ số int | gpt-oss đếm bằng o200k_base (jtokkit 1.1.0); model khác ước lượng có nhãn `estimated`; hệ số nhận số thập phân | `harness/context/ModelTokenCounters`, `PromptTokenBudget` |
| 3. Một `maxTokens` cho mọi vai trò | Completion theo vai trò và action; reviewer tăng theo số unit | `harness/gateway/CompletionBudgets` |
| 5. Chờ local 6 giờ | Lượt mới có deadline cấu hình được (mặc định 170 s) | `TutorTurnPipelineSettings`, `TurnDeadline` |
| 6. TEACH FIRST cho mọi lượt | Validator theo action; HINT/CHECK_ATTEMPT không bị ép bài giảng | `ActionOutputValidator`, `TutorAction.teachesFirst` |
| 7. Ví dụ mới vs verifier | Luật ví dụ chỉ lấy từ tài liệu trong prompt W1 | `GroundingPromptRules`, `TurnContextAssembler` |
| 8/9. Shared bỏ qua trạng thái; không có trạng thái lượt | Planner luật + trạng thái có version (`harness_turn_states`); đọc/ghi cache chung chỉ khi `plan.shareable()` | `TurnPlanner`, `LearnerTurnStateService`, `CourseAnswerPipelineService`, `TurnAnswerPipeline` |
| 10. Stream nháp trước khi kiểm | **Đã bỏ `AnswerStreamHub`** cùng endpoint SSE, streaming model và block Caddy; không đường nào stream nháp nữa | `TutorController`, `OpenRouterChatService`, `ChatGenerationGate`, `Ai_Turtor_FE/Caddyfile` |
| 11. Quota | Quota group theo `<family>:<model>`, có thể gộp bằng `llm.quota.groups`; giới hạn chưa biết thì chỉ theo dõi; writer giữ chỗ cho review bắt buộc trước khi gửi | `QuotaLedger`, `SourceGeneration.reviewRoom`, `application.yml llm.quota` |
| Strategy chưa chứng minh được áp dụng | 4 trạng thái tách riêng; chỉ gắn nhãn khi mục `plan:strategy` có trong prompt thực gửi và bài được giao | `StrategyTrace`, `TurnAnswerPipeline.deliver` |
| 12. (mới) `Set.of` có "dung" hai lần | Lớp không nạp được, mọi lượt có kế hoạch sẽ lỗi; đã bỏ phần tử trùng | `ActionOutputValidator.COMMON_WORDS` |
| 13. (lịch sử #7) Cắt mù 8.000 ký tự đầu bài cho quiz/tiêu đề học sâu | Cắt ở cuối khối markdown hoặc cuối dòng, không bao giờ trong khối code/công thức; vẫn tính bằng ký tự, provider layer đếm token | `CourseAnswerWorkerPipeline.limitWorkerContext` |
| W3 chọn tài liệu 8.000 ký tự | Đã chọn nguyên đoạn (`CheckerMaterialSelector`), không cắt giữa đoạn; giữ nguyên | `GroundingReview.checkerBlocks` |

Giới hạn còn lại:
- Sổ quota nằm trong bộ nhớ của từng tiến trình: nhiều instance backend dùng chung một key
  không thấy mức dùng của nhau.
- `tutor.turn-pipeline.llm-planner-enabled` chưa có `TurnPlanRefiner` nào: bật cũng không đổi gì.
- `/api/admin/eval/frozen-answer` không truyền `TurnPlan`, nên chỉ đo đường cũ.
