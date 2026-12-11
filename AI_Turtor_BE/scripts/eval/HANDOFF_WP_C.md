# Handoff: AI Tutor Phase 3.1, Work Package C (2026-12-12)

You are taking over a coding task midway from another agent. Read this whole file before touching
the repository. It tells you where the work stands, what you must not do, and exactly what is next.

## 0. How to work with this user

- Reply to the user in **Vietnamese**. Code, identifiers and commit messages stay in English.
- The user approves work package by package. **STOP after WP C** and wait for explicit approval
  before starting WP D. Inside WP C, commit one slice at a time (C1, C2, C3, C4), locally.
- Never fabricate test results, benchmarks, measurements or completion status. If you did not run
  it, say so. If the user tells you "ko cần test" (no tests), do not run tests, and say in your
  report that none were run.
- Do not claim visual verification unless you actually rendered the UI in a browser or emulator.

## 1. Source of truth

Read these, in this order:

1. `AI_Turtor_BE/scripts/eval/REMEDIATION_CHECKPOINT.md`: the running log of every phase, in
   Vietnamese. Sections: Phase 1, 2, 3, local live test, WP A (line ~196), WP B (~274), WP C (~348).
   §22 of the master prompt requires you to keep it updated after each slice: branch and commit,
   verified root causes, files and methods, changes, tests with actual results, decisions,
   remaining issues, exact next action.
2. The Phase 3.1 master prompt. The user holds it; the parts that matter now are quoted in
   section 5 below. If you need the full text, ask the user to paste it.
3. `AI_Turtor_BE/scripts/eval/README.md` (eval toolkit) before any measurement work.

## 2. Repository state

- Monorepo, single git repo: `AI_Turtor_BE` (Spring Boot 3.2.5, Java 17, MongoDB, Redis,
  Elasticsearch, langchain4j 0.32), `Ai_Turtor_FE` (React, Vite 8, JS/JSX, antd 6, react-query 5),
  `AI_Tutor_MB/ai_tutor` (Flutter).
- Remote: `origin` = `SeNgoNhatMinh/Ai_Turtor` on GitHub.
- Branch: `fix/phase3-grounded-generation`. HEAD `18457fd6`, pushed, in sync with origin.
  Base of Phase 3.1 was `fc86d665`.
- **Never commit** the untracked `.agents/`, `.archify/`, `.claude/`, `.cursor/`, `skills-lock.json`.
- A push to `main` triggers a Railway production deploy. Never push or merge to `main`.

Commits on top of `fc86d665` (oldest first):

| Commit | What |
|---|---|
| `1d129b98` | WP A: fail-closed claim-level grounding verification (units C1..Cn, evidence E1..Em, strict verdict parsing, one retry then busy message) |
| `51a30113` | WP B1: record the course material Worker 1 actually read (`GenerationEvidenceLog`) |
| `af15228c` | WP B2: citations come only from passages the verifier cited (`CitedChunks`) |
| `4e85a4d7` | WP B3/B4: cache reuse only while evidence/material versions are unchanged |
| `3d18f95e` | WP B4: `answerStatus` reported to clients and history |
| `9c650171` | WP B5: web PARTIAL notice + admin trace "Kiểm chứng" section |
| `dc3d4dd7` | WP B6: Flutter PARTIAL notice from `answerStatus` |
| `07d02b94` | C0: inline code never split into two units; back-referencing sentences ("Nhờ cơ chế này…", "Trong đoạn trên…") removed with what they point at; `POLICY_REVISION` 4 → 5 |
| `dacc60d6` | One trace id per tutor request (`RagTraceFilter.traceIdOf`), so admin traces show the student |
| `4f8b5d9a` | Web: unit ids and verdicts no longer break in the trace grounding table |
| `bde778d6` | Web: the leading scope ask-back quote ("Bạn muốn hỏi về … phải không?") renders as a small note (`src/utils/scopeNote.js`, `AiAnswer.jsx`) instead of a quoted passage with a copy button |
| `18457fd6` | Web: the scope note hint font 12.5px → 13.5px (user's own edit) |

Last verified test results (do not present these as re-run):

- Backend at `dacc60d6`: 947 tests, 0 failures, 3 skipped (the skipped ones are opt-in probes).
- Web at `4f8b5d9a`: contract tests 231/231; vitest 76 files / 272 tests; eslint clean on changed
  files; `vite build` OK.
- `bde778d6` and `18457fd6` were **not tested** (the user said no tests); only eslint ran.
- Flutter at `dc3d4dd7`: 294 pass, 1 failure that pre-exists on the base commit
  (`ai_markdown_body_test.dart: horizontal rules do not paint black separator lines`).

## 3. Rules that hold for everything you do

From the master prompt and the user's standing instructions:

- Preserve the AI Harness, Spring architecture, Mongo/Redis/Elasticsearch, teaching strategies,
  Worker 1/2/3 responsibilities, JS/JSX frontend (no TypeScript), the current UI and dark theme,
  the eval toolkit and the admin trace feature. No streaming. No new databases or frameworks.
- Fixed main model; never route grounded generation or verification through `openrouter/free`
  or any router that picks a different model per call.
- Respect provider TPM. Keep the 5,000-token input limit (`llm.max-input-tokens`). P0 rules
  (anti-hallucination) are never truncated.
- Insufficient material → refusal or teacher escalation. Unsupported content is removed, never
  delivered. Verifier failure → one retry, then the busy message. Cache never reuses an
  unverified answer.
- Small, cohesive classes split by responsibility; constructor injection; no god classes, silent
  catches, unbounded retries or magic numbers. Descriptive method names.
- Do not commit, push or merge without the user's authorization. Local per-slice commits during
  an approved work package are the established pattern; pushing needs the user to ask. No
  force-push. Never discard uncommitted changes. No destructive git commands.
- Never read or print `.env*` files or secrets. Never run `docker compose config` (it prints the
  resolved secrets). Never print tokens or passwords.
- Privacy: only read real student conversations or traces when the user authorizes it in your
  session. You are an external model; do not pull raw private traces into your context without
  that authorization. Local Mongo only, never Atlas. Do not read `backup/`.
- No live API evaluations without a budget the user approved. Do not read holdout labels; never
  claim a label was human-reviewed.
- Students never see internal unit ids, evidence ids, verifier JSON or chain-of-thought.
  Never fabricate source references.
- Line endings: check before editing. `markdown-dark.css`, `AnswerActionBar.jsx` and
  `chat-message-actions.css` (web) use CRLF; most other files use LF. Keep each file's style.
- Commit style: conventional prefix (`fix(ai):`, `feat(web):`…), short English subject, body
  explaining why. Look at `git log` for the house style.

## 4. Environment and commands

- Repo root path contains spaces and Vietnamese diacritics: `/Users/blaosak/Đồ Án 2`. Quote it.
  Shell is zsh: `$VAR` holding several paths does not word-split; use arrays.
- Backend tests (offline Maven):
  `export JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home && mvn -o test`
  (single class: `-Dtest=ClassName`; results in `target/surefire-reports`).
- Web (from `Ai_Turtor_FE`): `npm test` (contracts + vitest); `./node_modules/.bin/eslint <files>`;
  `./node_modules/.bin/vite build --outDir <temp dir> --emptyOutDir` (do not overwrite `dist`).
- Local Docker stack, compose project `ai_turtor_be`: `ai-tutor-api` (8085), Mongo offline
  (127.0.0.1:27017), Redis, Elasticsearch, n8n (5678), frontend (80). The Vite dev server on
  5173 proxies `/api` to 8085 and hot-reloads web source. Rebuild the API container, from
  `AI_Turtor_BE`, without reading the env files:
  ```
  docker compose -p ai_turtor_be -f docker-compose.deploy.yml -f docker-compose.offline.yml \
    -f docker-compose.local-cloud-ai.yml --env-file .env.deploy --env-file .env.offline build ai-tutor-api
  docker compose -p ai_turtor_be -f docker-compose.deploy.yml -f docker-compose.offline.yml \
    -f docker-compose.local-cloud-ai.yml --env-file .env.deploy --env-file .env.offline up -d --no-deps ai-tutor-api
  ```
  The running API container was built from `dacc60d6` (all backend commits so far). The port-80
  frontend container was not rebuilt for the web commits.
- Local Mongo query without printing credentials:
  `docker exec ai-tutor-mongodb-offline sh -c 'mongosh --quiet -u "$MONGO_INITDB_ROOT_USERNAME" -p "$MONGO_INITDB_ROOT_PASSWORD" --authenticationDatabase admin "${MONGO_APP_DB:-tutor_db}" --eval "..."'`
  Trace collections: `ai_worker_trace_events`, `harness_logs`. (Privacy rule above applies.)
- Headless browser checks: Playwright lives in `Ai_Turtor_FE/node_modules/playwright`; launch with
  `chromium.launch({ channel: 'chromium' })` because the headless shell binary is missing.

## 5. WP C requirements (verbatim from the master prompt)

**§15 Correct worker dependency order.** Inspect `CourseAnswerWorkerPipeline.run()` and
`CourseAnswerGenerationStageService.generate()`. Current reported order: Worker 1 → Worker 2/3 →
Grounding Review. Target order: Worker 1 → Grounding Review → Verified Lesson → Worker 2/3 →
Supplement Validation. Worker 2 and Worker 3 must not run when Worker 1: returns a valid refusal;
fails to generate usable content; fails grounding verification; produces no meaningful verified
lesson; is cancelled; exceeds the overall execution deadline. Preserve parallel execution between
independent Worker 2 and Worker 3 tasks after lesson verification. Do not introduce unnecessary
sequential stages. Inspect and preserve the specialized work-review and remediation flows.

**§16 Quiz generation.** Generate quizzes from the verified lesson and its relevant supporting
material. Do not generate unrelated questions from broad raw retrieval context. Verify: topic
relevance, correct answer, answer explanation, required question structure, appropriate
difficulty, compatibility with the current teaching strategy. Preserve intentionally incorrect
distractors. Remove unsupported quiz items. Do not regenerate endlessly when quiz validation
fails. Deliver the verified lesson without optional quiz content when appropriate.

**§17 Deep study and guided practice.** Generate deep-study titles relevant to the verified
lesson. Do not suggest topics that have no adequate support in the available material. Build
guided practice from verified educational content. Inspect the specialized `workReview` path,
which may bypass lesson grounding. Preserve valid grading of student submissions. Verify factual
explanations against evidence without incorrectly treating a student's deliberately incorrect
answer as an assertion made by the tutor. Add targeted regression tests.

**§18 Token and latency control.** Measure: actual LLM calls per user turn, total input tokens,
total output tokens, provider retries, verification overhead, P50/P95 latency where sufficient
measurements exist. Preserve the current 5,000-token input limit until provider-specific limits
are independently verified. Do not assume the character-to-token ratio of 3 is universally safe.
Do not increase the normal-path number of LLM calls without demonstrated justification. Reuse the
existing evaluation runner and approved API budgets.

**User's addition to §18:** when the Worker 1 prompt has to be cut, protect the short,
student-specific sections (LANGUAGE, ACTIVE PEDAGOGICAL DIRECTIVES, STUDENT LEARNING CONTEXT,
PERSONALIZED TUTORING, IN-CONVERSATION ADAPTATION) before generic style text, and write the
instructions more compactly. No extra LLM calls.

## 6. What the code does today (verify before changing; line numbers are approximate)

Paths below are under `AI_Turtor_BE/src/main/java/com/ragapi/`.

**Worker order today.** `harness/answer/orchestration/CourseAnswerWorkerPipeline.java`:
- `run()` (~L42) builds the Worker 2 quiz prompt, the Worker 3 deep-study prompt and the Worker 1
  scope text, then calls Worker 1 (~L201) and waits for it.
- Normal path (~L226–258): if Worker 1 returned text and it is not `[[NOT_IN_MATERIAL]]`, it runs
  Worker 2 ∥ Worker 3 immediately, through `workerOrchestrator.executeParallel`. This happens
  **before** the recovery retry and before the grounding check.
- `workReview` path (~L209–224): Worker 1 grades the submission, then Worker 2 writes a re-check
  quiz. There is no Worker 3.
- Remediation (`prepared.understandingRemediation()`) goes through the normal path with a
  different Worker 1 scope and a one-question Worker 2 prompt.
- Both follow-up prompts feed on `limitWorkerContext(context)`: raw retrieval context cut with
  `substring(0, 8000)`, possibly mid-line. Neither prompt sees the lesson.
- `produceUntilUsable` retries each follow-up worker up to `REQUIRED_FOLLOW_UP_ATTEMPTS = 3` times
  (bounded, but it counts toward §18 calls).
- `isUsableQuiz` only checks for ≥3 options A–C and an answer key. The normal prompt asks for
  4 options A–D; the remediation prompt asks for A–C.

**Lesson processing today.** `harness/answer/orchestration/CourseAnswerGenerationStageService.generate()` (~L76):
1. Gets `Outputs` from `run()`.
2. If needed, runs the recovery retry (`generateGroundedQualityFallbackAnswer`, ~L155).
3. Strips Worker 1's own quiz, deep-study and sources sections.
4. `checkGrounding = groundingCheckEnabled && !workReview` (~L218). A work review's text is
   **never grounding-checked**.
5. `GroundingReview.reviewLesson` (~L225) returns one of: `CHECK_FAILED` → busy message;
   `NOT_COVERED` or `NO_TEACHABLE_BODY` → refusal; `DELIVER` → the verified markdown.
6. If Worker 1 left out guided practice, `writeGuidedPractice` (~L271) writes it **sequentially**.
7. `GroundingReview.reviewSupplement` (~L279) checks the written practice and the quiz. It drops
   the **whole** quiz if any item is rejected.
8. Deep-study titles are appended (~L297) **without any check**.
9. The result is stored in the cache only if the lesson was checked (~L344).

**Grounding review.** `harness/answer/orchestration/GroundingReview.java`:
- `reviewLesson` (~L112) and `reviewSupplement` (~L160).
- Units come from `harness/answer/grounding/verification/ContentSegmenter`. Quiz items are
  `QUIZ_ITEM` units. The verifier rule in `harness/util/GroundingPromptRules` (~L59) already says
  wrong options are expected and only the question, the marked answer and the explanation are
  judged.
- Any change to the verification rules or the segmenting must bump
  `GroundingPromptRules.POLICY_REVISION` (now 5), so the cache drops answers checked the old way.

**Consequences today:**
- Worker 2 and 3 spend tokens on turns that later end in `CHECK_FAILED`, `NOT_COVERED`,
  `NO_TEACHABLE_BODY` or busy.
- They spend tokens on a lesson that the recovery retry later replaced.
- They ask questions about raw context rather than the lesson that was delivered.
- Deep-study titles are never verified.
- A work review's explanations are never verified.

**Token budget today.** `harness/util/PromptTokenBudget.java`, `fitGroundedSteps` (~L198):
1. It first **shrinks** `TRIMMABLE_SECTIONS`: ACTIVE PEDAGOGICAL DIRECTIVES and STUDENT LEARNING
   CONTEXT, the student-specific ones.
2. Then it **removes** `OPTIONAL_SECTIONS` in this order: IN-CONVERSATION ADAPTATION, CHATGPT-LIKE
   READABILITY, PERSONALIZED TUTORING, TEACHING STYLE, LANGUAGE, STUDENT LEARNING CONTEXT,
   ACTIVE PEDAGOGICAL DIRECTIVES.
3. Then it shrinks RESPONSE FORMAT and STRICT COURSE RAG RULES.
4. Then it shrinks the material down to a floor.

The checkpoint ("Phát hiện đưa vào WP C §18", in the WP B section) measured the effect:
- The Worker 1 prompt is about 34,000 characters and is cut to 15,000.
- LANGUAGE (665 chars), teaching style (2,206), personalization (2,809), in-conversation
  adaptation (641) and readability (1,547) are dropped entirely.
- The non-material part alone is about 17,300 characters.

Related code:
- The sections are built in `CourseAnswerGenerationStageService.buildPrompt` (~L664) and
  `harness/answer/generation/CourseAnswerPromptSections.java`.
- `application.yml` (~L145–150) sets `max-input-tokens: 5000` and `prompt-chars-per-token: 3`.
  The second value was measured as a 3.37–4.17 ratio over 31 calls.
- `PromptTokenBudget.CHARS_PER_TOKEN = 2` is the default for the overloads that take no ratio.

**Measurement hooks that already exist:**
- `service/llm/OpenRouterChatService` (~L544–555) logs one line per call:
  `LLM token usage: provider=…, model=…, inputTokens=…, outputTokens=…, promptChars=…`.
  `scripts/eval` consumes it.
- `AiWorkerTraceService` records worker events per trace id. Since `dacc60d6`, one request has
  one trace id, so per-turn aggregation by trace id is now reliable for new traces.
- Eval toolkit: `scripts/eval/{export_traces.js, build_candidates.py, run_eval.py, evalkit/,
  budget.example.json}`. Reuse it; do not recreate it.

## 7. Plan for the rest of WP C (proposed; confirm details against the code)

**C1 (§15): move Workers 2/3 after lesson verification.**
- Split `run()` into two parts:
  - lesson generation: Worker 1, returning the answer;
  - a follow-up step that `generate()` calls only after `reviewLesson` returns `DELIVER` (or,
    with the check off, after the existing deliverability guards pass) and the body is teachable.
- The follow-up step must not run on refusal, empty or busy output, `CHECK_FAILED`,
  `NOT_COVERED`, `NO_TEACHABLE_BODY`, cancellation (`ChatGenerationGate.GenerationCancelledException`)
  or an exceeded deadline. Find the deadline mechanism in `workerOrchestrator` and
  `LOCAL_FALLBACK_WAIT`.
- Keep W2 ∥ W3 in one `executeParallel` batch. Consider running `writeGuidedPractice` in the same
  batch, since it is sequential today. That keeps total latency close to today's: the review used
  to run after W2/W3 anyway.
- Keep the workReview flow working: grading by W1, then the W2 re-check quiz, no W3. Keep the
  remediation flow working: one easier question.
- Tests: extend `CourseAnswerGenerationStageServiceTest` with one case per skip condition, plus
  a case proving W2 and W3 still run in parallel.
- Do not increase normal-path LLM calls.

**C2 (§16): quiz from the verified lesson.**
- Feed W2 the verified lesson plus the evidence passages the check cited, not
  `limitWorkerContext(raw)`. Watch the prompt size against the 5,000-token budget.
- Remove only the rejected quiz items, then renumber, instead of dropping the whole quiz; keep
  distractors.
- Bound the regeneration. `produceUntilUsable` already caps at 3; decide whether a quiz that
  fails verification gets zero regenerations, and justify the choice.
- Align `isUsableQuiz` with the A–D format for normal quizzes and A–C for remediation.
- Strategy compatibility: the support level is already passed in.
- If the quiz fails, deliver the lesson without it (today's behavior; keep it).

**C3 (§17): deep study, guided practice, workReview.**
- Deep-study titles come from the verified lesson and cited passages. Either verify them in the
  existing supplement check (as units; no new LLM call) or derive them deterministically. Drop
  unsupported titles.
- Guided practice is written from the verified lesson. `writeGuidedPractice` already receives
  `answerBody`; check it gets the verified one.
- workReview: decide, with the user if the choice is a product decision, how to verify the
  tutor's factual explanations. Do not segment the student's quoted wrong answers or the
  per-blank verdict lines as tutor claims; `REVIEW_GRADE_HEADING` and `REVIEW_VERDICT` (~L808)
  already recognise them. Grading must keep working.
- Add regression tests: a wrong student answer quoted in a review must not be removed or flagged
  as a tutor claim, and a wrong tutor explanation in a review must be caught.

**C4 (§18): measurement and prompt protection.**
- Per-turn calls, input/output tokens, retries, verification overhead and P50/P95, from the
  token-usage log lines and/or trace events grouped by trace id.
- Offline measurement first. Any live run needs a budget the user approved.
- Report "insufficient data" rather than inventing percentiles.
- Reorder fitting so the student-specific sections listed in the user's addition survive before
  TEACHING STYLE, CHATGPT-LIKE READABILITY and RESPONSE FORMAT detail.
- Compact the generic instructions without losing P0/P1 rules. `WorkerOnePromptIntegrityTest`
  and `WorkerOnePromptFixture` guard prompt integrity; extend them.

After each slice:
1. Update the checkpoint.
2. Commit locally.
3. Run the full backend suite, plus web or Flutter if they were touched, unless the user says no
   tests.

At the end of WP C, deliver the §24 report and STOP. The report covers:
1. Root causes with file and method references.
2. Changes.
3. Files and their responsibilities.
4. Behavior before and after.
5. Tests.
6. Actual results.
7. Token and latency impact.
8. UI/UX impact.
9. Limitations.
10. Rollback (the commits to revert).
11. The approval needed for WP D.

## 8. Open items outside WP C (do not start without the user)

- Flutter still renders the scope ask-back as a markdown quote; the web fix (`bde778d6`) was not
  ported. The user was offered this port and has not answered.
- The user reported a flicker in the admin trace drawer (trace `a23056ac…`) that could not be
  reproduced in headless Chromium at 1440, 1100, 760, 700 and 420 px. It is waiting for a screen
  recording from the user.
- `evictRagAnswersForCourse` also deletes senior-reviewed cache entries. The senior UI does not
  show `materialChangedAt`.
- The two `answerStatus` pass-through lines in `TutorQueryTurn` have no test.
- In local Mongo, 213 traces have no route log nearby; where they come from is unchecked. Traces
  recorded before `dacc60d6` keep their split ids.
- C0 limitation: a sentence that re-mentions an example by name ("Khi người dùng truy cập
  `hello.jsp`…") has no back-reference word. It is removed only if the verifier marks it U.
- Verifier false positives (a correct definition removed) are model-dependent; they are measured
  in WP D.
- Earlier offers the user has not accepted:
  - Groq retry-after cooldown;
  - NVIDIA timeout;
  - syllabus-coverage flags;
  - Railway `NVIDIA_NIM_MODELS` update;
  - OpenRouter key renewal.

## 9. Exact next action

WP C is already approved (the user said "tiếp tục WP C"); C0 is done. Start **C1**:
1. Re-read `CourseAnswerWorkerPipeline.run()` and `CourseAnswerGenerationStageService.generate()`
   in full.
2. Write the failing tests for "Worker 2/3 do not run when the lesson check fails or refuses".
3. Split and move the follow-ups as described in section 7.
4. Run the tests and update the checkpoint.
5. Commit locally, report in Vietnamese, and continue to C2.
