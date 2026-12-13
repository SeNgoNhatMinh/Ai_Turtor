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
   kiểm lại, deadline cấu hình được, chỉ phát bài đã kiểm (sự kiện tiến độ, không stream nháp),
   ví dụ chỉ lấy từ tài liệu, chủ đề học sâu lấy từ danh mục chương.
5. **Tích hợp**: `TutorQueryTurn` gọi planner, truyền `TurnPlan` vào request, cập nhật trạng
   thái sau khi lưu tin nhắn; chạy toàn bộ test offline.

Không gọi model thật, không push, không restart môi trường đang chạy.
