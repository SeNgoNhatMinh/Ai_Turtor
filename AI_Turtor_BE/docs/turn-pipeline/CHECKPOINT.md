# Checkpoint: triển khai turn pipeline

Cập nhật lần cuối: 2026-12-13.

- Baseline `4162c4a4`; hợp đồng chung `a3ef0f86` (cờ `tutor.turn-pipeline.enabled`, mặc định tắt).
- Ba nhánh việc chạy song song trong worktree riêng: A (ngữ cảnh/ngân sách/provider/quota/
  telemetry), B (planner theo luật, trạng thái lượt học có version, cổng cache, strategy 4 trạng
  thái), C (pipeline W1→W3, action validator, probe, sửa một lần, deadline, progress stream).
- Tích hợp (nhánh chính): `CourseAnswerGateway.askPlannedTurn` + `CourseAnswerService.askPlannedTurn`
  truyền `TurnPlan` vào `CourseAnswerRequest`; `TutorQueryService.turnPipelineEnabled()`.
  Còn lại: gọi planner trong `TutorQueryTurn.chooseAnswer`, ghi trạng thái sau
  `saveExchangeWithMessages`, đổi chỗ lưu cache sang overload của B, chạy toàn bộ test.
- Chưa gọi model thật; chưa push; không restart môi trường đang chạy.
