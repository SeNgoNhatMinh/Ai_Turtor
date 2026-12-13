# Checkpoint: triển khai turn pipeline

Cập nhật lần cuối: 2026-12-13.

## Trạng thái

- Nhánh `fix/phase3-grounded-generation`, chưa push. Baseline `4162c4a4`.
- Các commit cục bộ, theo thứ tự:
  - `a3ef0f86`: hợp đồng chung, cờ mặc định tắt.
  - `ca35a9b7`: `askPlannedTurn`.
  - `841db624` (A): ngữ cảnh, ngân sách, provider, quota, telemetry.
  - `3e8cc2d1` (B): planner theo luật, trạng thái lượt học, cổng cache.
  - `272533ca` (C): pipeline W1 → W3.
  - Ba merge `53755f12`, `aaadea02`, `993c1466`.
  - Commit tích hợp ngay sau `993c1466`: nối `TutorQueryTurn`, bỏ `AnswerStreamHub`, sửa lỗi, thêm test.
- Ba nhánh agent (`agent-a/context-budget`, `agent-b/turn-state`, `agent-c/turn-pipeline`) và
  worktree của chúng trong `.claude/worktrees/` vẫn còn. Cả ba đã được gộp vào nhánh này.
- Chưa gọi model thật lần nào. Không push, không deploy, không restart môi trường đang chạy.

## Đã làm trong bước tích hợp

1. `TutorQueryTurn.chooseAnswer` khi `plansTurns()` trả về true (cờ bật, có cả planner và state store):
   - Chọn strategy.
   - Gọi planner theo luật, rồi đặt `sharedAnswer = sharedAnswer && plan.shareable()`.
   - Ba nhánh trả lời đi qua `askPlannedTurn` / `askPlannedProvenanceTurn`: câu dùng chung, câu có
     ngữ cảnh riêng của sinh viên, và provenance.
   - Greeting, scope, refuse và learning path không lập kế hoạch.
2. `recordTurnState` chạy sau `saveExchangeWithMessages`. Hàm này ghi `TurnOutcome` vào
   `harness_turn_states` theo CAS trên version. Nội dung ghi: câu hỏi đang chờ, lỗi đã dạy lại,
   và 4 trạng thái của strategy.
3. Cache chung:
   - `CourseAnswerService.askPlannedTurn`: plan dùng chung thì bỏ ngữ cảnh riêng của sinh viên.
   - Cache chỉ được đọc (`CourseAnswerPipelineService`) và ghi (`TurnAnswerPipeline`) khi `plan.shareable()`.
4. Bỏ `AnswerStreamHub` theo yêu cầu của người dùng:
   - Endpoint `GET /api/ai/answer-stream/{traceId}`.
   - Streaming model trong `OpenRouterChatService`.
   - `LlmProviderChain.isStreamingFallbackCandidate`.
   - Block Caddy tương ứng trong `Ai_Turtor_FE/Caddyfile`.
   - FE không subscribe stream này từ commit `47ec696c`.
5. Sửa lỗi:
   - `ActionOutputValidator.COMMON_WORDS` có "dung" hai lần, nên `Set.of` ném lỗi khi nạp lớp.
     Hậu quả là mọi lượt có kế hoạch đều hỏng.
   - `CourseAnswerWorkerPipeline.limitWorkerContext` cắt mù ở 8.000 ký tự. Nay hàm cắt ở cuối khối
     hoặc cuối dòng, và không bao giờ cắt trong khối code hay công thức.
6. Test mới:
   - `TurnAnswerPipelineTest` (11 test).
   - `TutorDialogueScenarioTest` (2 test).
   - `TutorQueryPlannedTurnTest` (2 test, chạy từ `TutorQueryService.query`).
   - `WorkerContextLimitTest` (5 test).

## Lệnh đã chạy

Tất cả chạy offline trong `AI_Turtor_BE/`, với `JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home`.

| Lệnh | Kết quả |
|---|---|
| `mvn -o -DskipTests test-compile` | Thành công |
| `mvn -o test` (toàn bộ, trên cây đã gộp, trước khi sửa `limitWorkerContext`) | 1074 test, 0 fail, 0 error, 3 skip |
| `mvn -o test` (toàn bộ, sau mọi thay đổi) | 1079 test, 0 fail, 0 error, 3 skip, BUILD SUCCESS |
| Kiểm đột biến: bỏ `&& state.turnPlan.shareable()` trong `TutorQueryTurn` | `TutorQueryPlannedTurnTest` fail đúng như mong đợi. Code đã được khôi phục. |

## Còn lại

- Chạy live theo [LIVE_RUN_PLAN.md](LIVE_RUN_PLAN.md), sau khi nhóm duyệt ngân sách.
- Ước lượng token cho các model không phải gpt-oss vẫn là phép chia ký tự, có nhãn `estimated`.
- Sổ quota nằm trong bộ nhớ của từng tiến trình. Nếu chạy nhiều instance backend, các instance
  không thấy mức dùng của nhau.
- Chưa có `TurnPlanRefiner` nào được cài, nên bật `tutor.turn-pipeline.llm-planner-enabled` cũng không đổi gì.
- Runner `e2e` gửi `persist=false`, nên không ghi trạng thái. Các lượt có trạng thái (HINT,
  CHECK_ATTEMPT, RETEACH) phải đo bằng hội thoại nhiều lượt; xem kế hoạch chạy live.

## Bước tiếp theo

1. Nhóm duyệt ngân sách trong `eval-data/budget.approved.json`, dựa trên
   `scripts/eval/budget.turn-pipeline.example.json`.
2. Chạy `e2e` hai lần trên cùng bộ ca: một lần tắt cờ (nền), một lần bật cờ.
3. Gán nhãn, chấm điểm, và đọc các dòng log `turn_pipeline` / `LLM token usage`.
