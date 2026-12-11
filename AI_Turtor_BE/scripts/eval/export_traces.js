// Read-only export of tutor turns for evaluation candidates. Run it only with the team's
// authorisation, preferably as a read-only database user, and write the output under eval-data/raw/
// (git-ignored). The output still holds personal data: build_candidates.py removes it.
//
//   SINCE=2026-11-01 LIMIT=400 mongosh "$MONGO_URI" --quiet --file scripts/eval/export_traces.js \
//     > eval-data/raw/export.jsonl
//
// Env: SINCE / UNTIL (ISO dates), LIMIT (assistant turns, newest first, default 400),
//      HISTORY (earlier messages kept per turn, default 6).
// Lines: {"kind":"turn"|"gold"|"pii"|"summary", ...}. Gold questions marked holdout are never read.

const SINCE = new Date(process.env.SINCE || "2026-11-01T00:00:00Z");
const UNTIL = new Date(process.env.UNTIL || "2100-01-01T00:00:00Z");
const LIMIT = parseInt(process.env.LIMIT || "400", 10);
const HISTORY = parseInt(process.env.HISTORY || "6", 10);
const LINK_SLACK_MS = 5000;
const TERMINAL = ["SUCCESS", "CACHED", "SKIPPED", "FAILED"];
const STUDENT = ["STUDENT", "student", "USER", "user"];
const ASSISTANT = ["ASSISTANT", "assistant", "AI", "ai"];
const STAFF = ["TEACHER", "SENIOR_MENTOR", "MENTOR", "ADMIN"];

function sid(value) {
  if (value === null || value === undefined) return null;
  if (typeof value === "object" && typeof value.toHexString === "function") return value.toHexString();
  return String(value);
}
function iso(value) {
  return value instanceof Date ? value.toISOString() : value === undefined ? null : value;
}
function idQuery(id) {
  const ids = [id];
  try { if (/^[0-9a-f]{24}$/i.test(id)) ids.push(ObjectId(id)); } catch (e) { /* keep the string form */ }
  return { _id: { $in: ids } };
}
function emit(obj) { print(JSON.stringify(obj)); }

const userIds = new Set();
let linked = 0, ambiguous = 0, unlinked = 0, turns = 0;

const assistants = db.ai_messages
  .find({ role: { $in: ASSISTANT }, createdAt: { $gte: SINCE, $lt: UNTIL } })
  .sort({ createdAt: -1 })
  .limit(LIMIT)
  .toArray();

for (const m of assistants) {
  const earlier = db.ai_messages
    .find({ conversationId: m.conversationId, createdAt: { $lte: m.createdAt }, _id: { $ne: m._id } })
    .sort({ createdAt: -1 })
    .limit(HISTORY + 1)
    .toArray();
  const questionIndex = earlier.findIndex((x) => STUDENT.includes(x.role));
  if (questionIndex < 0) continue;
  const question = earlier[questionIndex];
  const history = earlier.slice(questionIndex + 1).reverse();
  const next = db.ai_messages
    .find({ conversationId: m.conversationId, createdAt: { $gt: m.createdAt }, role: { $in: STUDENT } })
    .sort({ createdAt: 1 })
    .limit(1)
    .toArray()[0];
  const conversation = m.conversationId ? db.ai_conversations.findOne(idQuery(m.conversationId)) : null;
  const route = db.harness_logs.findOne(
    { conversationId: m.conversationId, eventType: "ROUTE_DECIDED",
      createdAt: { $gte: question.createdAt, $lte: m.createdAt } },
    { sort: { createdAt: -1 }, projection: { mode: 1, metadata: 1 } });

  // Worker events carry their own trace id, not the request's: link by time, between the
  // student's message and the reply. Two pipelines finishing in that window = ambiguous, no link.
  const terminal = db.ai_worker_trace_events
    .find({ stage: "REQUEST", status: { $in: TERMINAL },
            createdAt: { $gte: question.createdAt, $lte: new Date(m.createdAt.getTime() + LINK_SLACK_MS) } },
          { projection: { traceId: 1 } })
    .toArray();
  const traceIds = [...new Set(terminal.map((e) => e.traceId))];
  let trace = null;
  if (traceIds.length === 1) {
    linked++;
    trace = {
      traceId: traceIds[0],
      link: "time-window",
      events: db.ai_worker_trace_events.find({ traceId: traceIds[0] }).sort({ createdAt: 1 }).toArray().map((e) => ({
        workerId: e.workerId, workerName: e.workerName, stage: e.stage, status: e.status, model: e.model,
        durationMs: e.durationMs, detail: e.detail, output: e.output || e.outputPreview || null,
        outputTruncated: e.outputTruncated === true, createdAt: iso(e.createdAt),
      })),
    };
  } else if (traceIds.length > 1) {
    ambiguous++;
  } else {
    unlinked++;
  }

  [m.userId, question.userId, conversation && conversation.userId].forEach((u) => { if (u) userIds.add(sid(u)); });
  turns++;
  emit({
    kind: "turn",
    assistantMessageId: sid(m._id),
    conversationId: sid(m.conversationId),
    userId: sid(question.userId || m.userId),
    courseId: conversation ? conversation.courseId : null,
    classId: conversation ? conversation.classId : null,
    mode: m.mode || null,
    route: route ? { mode: route.mode || null, subIntent: route.metadata ? route.metadata.subIntent : null,
                     strategy: route.metadata ? route.metadata.strategy : null } : null,
    question: { text: question.content, createdAt: iso(question.createdAt) },
    history: history.map((x) => ({ role: STUDENT.includes(x.role) ? "student" : "tutor", text: x.content })),
    answer: {
      text: m.content, createdAt: iso(m.createdAt), groundingType: m.groundingType || null,
      confidence: m.confidence === undefined ? null : m.confidence,
      escalationId: m.questionEscalationId ? "present" : null,
      teachingStrategy: m.teachingStrategy || null,
      sources: (m.sourceEvidence || []).map((s) => ({
        chunkId: s.chunkId || null, materialId: s.materialId || null, materialTitle: s.materialTitle || null,
        chapter: s.chapter || null, pageStart: s.pageStart || null, pageEnd: s.pageEnd || null,
        excerpt: s.excerpt || null, sourceKind: s.sourceKind || null,
      })),
    },
    nextStudentMessage: next ? next.content : null,
    traceLinkCandidates: traceIds.length,
    trace,
  });
}

let gold = 0;
db.harness_gold_qa.find({ holdout: { $ne: true }, status: { $ne: "REJECTED" } }).forEach((g) => {
  gold++;
  emit({
    kind: "gold", goldId: sid(g._id), courseId: g.courseId || null, chapter: g.chapter || null,
    question: g.question || null, goldAnswer: g.goldAnswer || null, usage: g.usage || null,
    status: g.status || null, difficulty: g.difficulty || null,
    examAiAnswer: g.examAiAnswer || null, examPassed: g.examPassed === undefined ? null : g.examPassed,
  });
  if (g.authorId) userIds.add(sid(g.authorId));
});

// People to redact: everyone in the exported turns, plus staff, whose names appear in notes.
const people = db.users.find(
  { $or: [{ _id: { $in: [...userIds].flatMap((id) => idQuery(id)._id.$in) } }, { role: { $in: STAFF } }] },
  { projection: { fullName: 1, studentCode: 1, email: 1, phone: 1, username: 1 } }).toArray();
people.forEach((p) => emit({ kind: "pii", userId: sid(p._id), fullName: p.fullName || null,
  studentCode: p.studentCode || null, email: p.email || null, phone: p.phone || null, username: p.username || null }));

emit({ kind: "summary", since: iso(SINCE), until: iso(UNTIL), turns, gold, people: people.length,
       traceLinked: linked, traceAmbiguous: ambiguous, traceUnlinked: unlinked });
