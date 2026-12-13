package com.ragapi.harness.answer.orchestration;

import com.ragapi.dto.AnswerProvenance;
import com.ragapi.dto.AnswerStatus;
import com.ragapi.dto.CourseRagAnswer;
import com.ragapi.dto.RagSourceEvidence;
import com.ragapi.dto.TurnPipelineTrace;
import com.ragapi.harness.aiworker.AiWorkerOrchestrator;
import com.ragapi.harness.aiworker.AiWorkerResult;
import com.ragapi.harness.aiworker.AiWorkerTraceService;
import com.ragapi.harness.answer.generation.CourseAnswerGenerationService;
import com.ragapi.harness.answer.generation.CourseAnswerPromptSections;
import com.ragapi.harness.answer.generation.TurnCallContext;
import com.ragapi.harness.answer.grounding.CourseAnswerEvidenceService;
import com.ragapi.harness.answer.grounding.GenerationEvidenceLog;
import com.ragapi.harness.answer.grounding.evidence.CitedChunks;
import com.ragapi.harness.answer.grounding.verification.EvidenceSnapshot;
import com.ragapi.harness.answer.grounding.verification.GenerationEvidence;
import com.ragapi.harness.answer.policy.CourseAnswerRequestPolicyService;
import com.ragapi.harness.context.CompiledPrompt;
import com.ragapi.harness.context.ContextOverflowException;
import com.ragapi.harness.context.ContextPack;
import com.ragapi.harness.context.PromptSource;
import com.ragapi.harness.gateway.CompletionBudgets;
import com.ragapi.harness.gateway.LlmCall;
import com.ragapi.harness.gateway.LlmReply;
import com.ragapi.harness.gateway.LlmRole;
import com.ragapi.harness.model.CourseAnswerRequest;
import com.ragapi.harness.model.RetrievedCourseChunk;
import com.ragapi.harness.review.CanonicalTutorAnswerCacheService;
import com.ragapi.harness.review.MaterialVersionService;
import com.ragapi.harness.turn.TurnPlan;
import com.ragapi.harness.turn.TutorAction;
import com.ragapi.harness.turn.TutorTurnPipelineSettings;
import com.ragapi.harness.util.AnswerSourceSection;
import com.ragapi.harness.util.GroundedContentGuard;
import com.ragapi.harness.util.GuidedPracticeGuard;
import com.ragapi.harness.util.NumberedAnswerHeadings;
import com.ragapi.harness.util.StudentAnswerCompletenessGuard;
import com.ragapi.harness.util.StudentChatIntentDetector;
import com.ragapi.harness.util.StudentFacingMessages;
import com.ragapi.harness.util.StudentVoiceFilter;
import com.ragapi.service.chat.AnswerStreamHub;
import com.ragapi.service.chat.ChatGenerationGate;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.task.TaskTimeoutException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * One planned turn (W2 planned it, W1 writes, W3 checks). Worker 1 writes the answer the turn's action
 * asks for from a compiled context, with at most one short probe question; the probe is checked in the
 * same call as the answer. An answer that breaks its action's rules, or loses its teachable body to
 * the check, gets one repair, and the repaired answer is checked again from the start. Worker 2's long
 * quiz runs only when the plan asks for it; deep-study topics come from the chapter catalog. Every wait
 * and model call uses the turn deadline, and the student's live view shows progress, then only the
 * checked answer. Telemetry holds ids, counts and hashes, never prompt text or student data.
 */
@Slf4j
final class TurnAnswerPipeline {

    /** The student's live view of this turn; absent when answer streaming is off. */
    record StreamTarget(AnswerStreamHub hub, String traceId, String ownerId) {
        void hold() {
            hub.holdDrafts(traceId, ownerId);
        }

        void progress(String stage) {
            hub.progress(traceId, stage);
        }

        void publish(String text) {
            hub.publishVerified(traceId, ownerId, text);
        }
    }

    private static final int REPAIR_NOTE_ITEMS = 6;
    private static final int REPAIR_NOTE_ITEM_CHARS = 240;

    private final CourseAnswerGenerationStageService stage;
    private final CourseAnswerGenerationService generationService;
    private final CourseAnswerPromptSections sections;
    private final CourseAnswerEvidenceService evidenceService;
    private final CanonicalTutorAnswerCacheService answerCacheService;
    private final CourseAnswerResultService resultService;
    private final AiWorkerTraceService traceService;
    private final AiWorkerOrchestrator workerOrchestrator;
    private final TutorTurnPipelineSettings settings;
    private final GenerationEvidenceLog generationEvidenceLog;
    private final DeepStudyCatalogTopics deepStudyTopics;
    private final StreamTarget stream;

    TurnAnswerPipeline(CourseAnswerGenerationStageService stage,
                       CourseAnswerGenerationService generationService,
                       CourseAnswerPromptSections sections,
                       CourseAnswerEvidenceService evidenceService,
                       CanonicalTutorAnswerCacheService answerCacheService,
                       CourseAnswerResultService resultService,
                       AiWorkerTraceService traceService,
                       AiWorkerOrchestrator workerOrchestrator,
                       TutorTurnPipelineSettings settings,
                       GenerationEvidenceLog generationEvidenceLog,
                       DeepStudyCatalogTopics deepStudyTopics,
                       StreamTarget stream) {
        this.stage = stage;
        this.generationService = generationService;
        this.sections = sections;
        this.evidenceService = evidenceService;
        this.answerCacheService = answerCacheService;
        this.resultService = resultService;
        this.traceService = traceService;
        this.workerOrchestrator = workerOrchestrator;
        this.settings = settings;
        this.generationEvidenceLog = generationEvidenceLog;
        this.deepStudyTopics = deepStudyTopics == null ? DeepStudyCatalogTopics.NONE : deepStudyTopics;
        this.stream = stream;
    }

    CourseRagAnswer generate(CourseAnswerPreparation prepared) {
        long started = System.nanoTime();
        TurnPlan plan = prepared.request().turnPlan();
        TurnDeadline deadline = new TurnDeadline(prepared.backendStartedNanos(), settings.deadlineSeconds());
        String turnId = hasText(plan.turnId()) ? plan.turnId() : traceService.currentTraceId();
        Trace trace = new Trace(turnId, plan);
        if (stream != null) {
            stream.hold();
        }
        progress("planned");
        CourseRagAnswer result;
        try {
            deadline.remaining();
            TurnCallContext calls = new TurnCallContext(turnId, plan.baseStateVersion(), deadline.instant());
            result = run(prepared, plan, deadline, calls, trace);
        } catch (TaskTimeoutException timeout) {
            log.warn("Planned turn ran past its {}-second deadline", settings.deadlineSeconds());
            trace.verification = "DEADLINE";
            result = resultService.softUnavailable(StudentFacingMessages.GENERATION_BUSY, prepared.sourceLabels());
        } catch (ChatGenerationGate.GenerationCancelledException cancelled) {
            throw cancelled;
        } catch (RuntimeException failure) {
            if (failure.getCause() instanceof ChatGenerationGate.GenerationCancelledException cancelled) {
                throw cancelled;
            }
            log.error("Planned turn failed: {}", failure.getMessage(), failure);
            trace.verification = "ERROR";
            result = resultService.softUnavailable(StudentFacingMessages.GENERATION_BUSY, prepared.sourceLabels());
        }
        trace.elapsedMs = (System.nanoTime() - started) / 1_000_000L;
        TurnPipelineTrace record = trace.toRecord();
        if (result != null) {
            result.setTurnTrace(record);
        }
        logTelemetry(record);
        progress("done");
        return result;
    }

    private CourseRagAnswer run(CourseAnswerPreparation prepared, TurnPlan plan, TurnDeadline deadline,
                                TurnCallContext calls, Trace trace) {
        CourseAnswerRequest request = prepared.request();
        TutorAction action = plan.action() == null ? TutorAction.EXPLAIN : plan.action();
        boolean probeAllowed = plan.probeAllowed() && !request.textbookOnly();
        String question = stage.questionWithTextbookWording(prepared);
        boolean compactLocal = generationService.isOllamaOnlyActive();
        TurnContextAssembler assembler = new TurnContextAssembler(sections);
        ActionOutputValidator validator = new ActionOutputValidator(stage::hasTeachableBody,
                stage::hasExplanationBeforeQuiz);
        Predicate<String> keepsShape = text -> validator.validate(plan, text, prepared.question()).ok();
        String repairNote = null;
        while (true) {
            workerOrchestrator.checkCancellation();
            deadline.remaining();
            progress(repairNote == null ? "writing" : "repairing");
            ContextPack pack = assembler.assemble(prepared, plan, question, compactLocal, probeAllowed, repairNote);
            LlmReply reply;
            try {
                reply = write(pack, action, calls, deadline, prepared, repairNote != null);
            } catch (ContextOverflowException overflow) {
                log.warn("Planned turn: the required context needs {} tokens, over the {}-token budget; "
                        + "it is not sent shortened", overflow.protectedTokens(), overflow.budgetTokens());
                trace.verification = "OVERFLOW";
                return resultService.softUnavailable(StudentFacingMessages.GENERATION_BUSY, prepared.sourceLabels(),
                        AnswerStatus.GENERATION_UNAVAILABLE);
            }
            trace.writer(reply);
            String text = reply == null ? null : reply.text();
            if (!hasText(text) || StudentFacingMessages.isUnavailableMessage(text)) {
                log.warn("Planned turn: Worker 1 returned no usable answer");
                trace.verification = "UNAVAILABLE";
                return resultService.softUnavailable(StudentFacingMessages.GENERATION_BUSY, prepared.sourceLabels());
            }
            if (StudentFacingMessages.isInsufficientMaterialAnswer(text)) {
                log.warn("Planned turn: Worker 1 declined, the material does not teach the question");
                trace.verification = "NOT_COVERED";
                return stage.cannotTeachFromMaterial(request, prepared);
            }
            text = GroundedContentGuard.stripUnsupportedOptionalSections(text, prepared.context());
            if (StudentAnswerCompletenessGuard.containsAbbreviatedExampleOutput(text)) {
                text = StudentAnswerCompletenessGuard.removeAbbreviatedExampleOutputs(text);
            }
            ProbeSection.Split split = ProbeSection.split(text);
            String body = withoutWriterExtras(split.body());
            String probe = probeAllowed ? split.probe() : null;
            ActionOutputValidator.Result shape = validator.validate(plan, body, prepared.question());
            if (!shape.ok()) {
                trace.rejectedRule = shape.rule();
                log.warn("Planned turn: Worker 1's {} answer broke rule {}", action, shape.rule());
                if (trace.repairs < settings.maxRepairs()) {
                    trace.repairs++;
                    repairNote = "It broke this rule: " + shape.reason() + ".";
                    continue;
                }
                trace.verification = "REFUSED";
                return resultService.softUnavailable(StudentFacingMessages.GENERATION_BUSY, prepared.sourceLabels());
            }
            progress("checking");
            deadline.remaining();
            GroundingReview review = new GroundingReview(generationService, traceService, writers(), calls);
            GroundingReview.CheckedTurn checked = review.reviewLessonWithProbe(body, probe, prepared, keepsShape,
                    action.teachesFirst());
            deadline.remaining();
            GroundingReview.Lesson lesson = checked.lesson();
            trace.removedUnits = lesson.removed();
            trace.probeDropped = checked.probeDropped();
            switch (lesson.outcome()) {
                case CHECK_FAILED -> {
                    trace.verification = "CHECK_FAILED";
                    return resultService.softUnavailable(StudentFacingMessages.GENERATION_BUSY,
                            prepared.sourceLabels(), AnswerStatus.VERIFICATION_UNAVAILABLE);
                }
                case NOT_COVERED -> {
                    log.warn("Planned turn: the check found the material does not cover the question");
                    trace.verification = "NOT_COVERED";
                    return stage.cannotTeachFromMaterial(request, prepared);
                }
                case NO_TEACHABLE_BODY -> {
                    trace.rejectedRule = "check-removed-body";
                    if (trace.repairs < settings.maxRepairs()) {
                        trace.repairs++;
                        repairNote = removedNote(checked.rejectedTexts());
                        continue;
                    }
                    log.warn("Planned turn: the check removed {} unit(s) and no usable answer is left",
                            lesson.removed());
                    trace.verification = "REFUSED";
                    return stage.cannotTeachFromMaterial(request, prepared);
                }
                case DELIVER -> {
                    return deliver(prepared, plan, checked, review, reply, deadline, trace);
                }
            }
        }
    }

    /** Worker 1's call for this turn, run as the "worker-1" task so it is traced and can be cancelled. */
    private LlmReply write(ContextPack pack, TutorAction action, TurnCallContext calls, TurnDeadline deadline,
                           CourseAnswerPreparation prepared, boolean repair) {
        String operation = repair ? "writer.repair" : "writer." + action.name().toLowerCase(Locale.ROOT);
        LlmCall call = calls.call(LlmRole.WRITER, operation, PromptSource.of(pack), prepared.question(),
                CompletionBudgets.writer(action));
        AtomicReference<LlmReply> answered = new AtomicReference<>();
        AtomicReference<ContextOverflowException> overflow = new AtomicReference<>();
        Map<String, Supplier<String>> task = Map.of("worker-1", () -> {
            deadline.remaining();
            try {
                LlmReply reply = generationService.callModel(call);
                answered.set(reply);
                return reply == null ? null : reply.text();
            } catch (ContextOverflowException tooLarge) {
                overflow.set(tooLarge);
                return null;
            }
        });
        AiWorkerResult<String> result = workerOrchestrator.executeParallel(task, deadline.remaining()).get("worker-1");
        deadline.remaining();
        if (overflow.get() != null) {
            throw overflow.get();
        }
        if (result == null || result.status() != AiWorkerResult.Status.SUCCESS) {
            log.warn("Planned turn: Worker 1 call ended {}", result == null ? "without a result" : result.status());
            return null;
        }
        LlmReply reply = answered.get();
        if (reply != null && hasText(reply.text())) {
            traceService.recordOutput(traceService.currentTraceId(), "worker-1",
                    "Worker 1 · Answer Generator (" + action.name() + (repair ? ", repair" : "") + ")",
                    "GENERATE_ANSWER", reply.text(), result.durationMs());
        }
        return reply;
    }

    private CourseRagAnswer deliver(CourseAnswerPreparation prepared, TurnPlan plan,
                                    GroundingReview.CheckedTurn checked, GroundingReview review, LlmReply reply,
                                    TurnDeadline deadline, Trace trace) {
        CourseAnswerRequest request = prepared.request();
        GroundingReview.Lesson lesson = checked.lesson();
        String answerBody = lesson.falsePremise()
                ? StudentFacingMessages.withPremiseCorrection(lesson.markdown())
                : lesson.markdown();
        // Citations come from the course material the check cited, never from the model.
        List<RetrievedCourseChunk> lessonCited = CitedChunks.of(passageTexts(lesson.cited()), prepared.chunks());
        answerBody = AnswerSourceSection.replace(answerBody,
                evidenceService.buildSourceLabels(lessonCited, prepared.materialsById()));

        boolean activitiesAllowed = !request.textbookOnly() && !lesson.cited().isEmpty();
        boolean longQuiz = activitiesAllowed && plan.longQuizRequested();
        boolean practice = activitiesAllowed && plan.awaitStudent() == TurnPlan.AwaitStudent.TRY_EXERCISE
                && !GuidedPracticeGuard.hasUsablePractice(lesson.markdown());
        // The model-written deep-study titles stay only for the lesson deep path; every other turn uses the catalog.
        boolean deepPathTitles = activitiesAllowed && plan.deepStudyRequested()
                && "LESSON_DEEP_PATH".equalsIgnoreCase(request.teachingMode());
        GroundingReview.Supplement supplement = GroundingReview.Supplement.EMPTY;
        if (longQuiz || practice || deepPathTitles) {
            progress("activities");
            CourseAnswerWorkerPipeline workers = new CourseAnswerWorkerPipeline(generationService, traceService,
                    workerOrchestrator, prepared, deadline.budget(), true);
            CourseAnswerWorkerPipeline.FollowUps followUps = workers.generateLessonActivities(lesson,
                    new LessonActivities(longQuiz, practice, deepPathTitles), practice);
            deadline.remaining();
            supplement = review.reviewSupplement(followUps.practice(), followUps.quiz(),
                    CourseAnswerWorkerPipeline.normalizeDeepStudyTitles(followUps.deepStudy()), prepared);
            deadline.remaining();
        }
        if (practice) {
            answerBody = GuidedPracticeGuard.ensure(answerBody,
                    CourseAnswerRequestPolicyService.reviewConcept(prepared.question()),
                    CourseAnswerWorkerPipeline.resolveSupportLevel(request), supplement.practice());
        }
        StringBuilder finalContent = new StringBuilder(answerBody.trim());
        String quiz = hasText(supplement.quiz()) ? supplement.quiz() : checked.probe();
        if (hasText(quiz)) {
            finalContent.append("\n\n").append(ProbeSection.HEADING).append("\n\n")
                    .append(CourseAnswerWorkerPipeline.normalizeWorkerQuizMarkdown(quiz));
        }
        String deepStudy = hasText(supplement.deepStudy()) ? supplement.deepStudy()
                : plan.deepStudyRequested() && !request.textbookOnly()
                ? deepStudyTopics.topics(prepared.courseId(), plan.targetConcept(), prepared.question())
                : "";
        if (hasText(deepStudy)) {
            String heading = StudentChatIntentDetector.isLessonDeepTeach(prepared.question())
                    ? "Học tiếp phần này" : "Học chuyên sâu";
            finalContent.append("\n\n## ").append(heading).append("\n\n").append(deepStudy);
        }
        String answer = NumberedAnswerHeadings.number(StudentVoiceFilter.clean(finalContent.toString()));
        trace.probeDelivered = !hasText(supplement.quiz()) && hasText(checked.probe());

        List<EvidenceSnapshot.Passage> cited = new ArrayList<>(lesson.cited());
        cited.addAll(supplement.cited());
        List<String> checkFingerprints = new ArrayList<>(lesson.evidenceFingerprints());
        checkFingerprints.addAll(supplement.evidenceFingerprints());
        List<RetrievedCourseChunk> alignedChunks = CitedChunks.of(passageTexts(cited), prepared.chunks());
        List<String> alignedSourceLabels = evidenceService.buildSourceLabels(alignedChunks, prepared.materialsById());
        List<RagSourceEvidence> alignedSourceEvidence = evidenceService.buildSourceEvidence(
                alignedChunks, prepared.courseId(), prepared.materialsById(), answer);
        CourseRagAnswer generated = CourseRagAnswer.builder()
                .answer(answer)
                .confidence(prepared.confidence())
                .sources(alignedSourceLabels)
                .sourceEvidence(alignedSourceEvidence)
                .groundingType(prepared.groundingType())
                .escalationRecommended(false)
                .escalationReason(null)
                .answerStatus(AnswerStatus.ofCheckedLesson(lesson.removed()))
                .build();
        // The strategy counts only when it was in the prompt the delivered answer was written from.
        boolean strategyIncluded = reply != null && reply.prompt() != null
                && reply.prompt().includes(TurnContextAssembler.STRATEGY_UNIT);
        generated.setTeachingStrategyApplied(strategyIncluded);
        List<GenerationEvidence> writers = writers();
        generated.setProvenance(new AnswerProvenance(
                prepared.chunks() == null ? List.of()
                        : prepared.chunks().stream().map(CitedChunks::key).distinct().toList(),
                writers.stream().map(writer -> writer.provider() + "/" + writer.model()).distinct().toList(),
                writers.stream().map(GenerationEvidence::fingerprint).toList(),
                checkFingerprints,
                alignedChunks.stream().map(CitedChunks::key).distinct().toList(),
                lesson.removed(),
                Instant.now(),
                MaterialVersionService.versionsOf(alignedChunks, prepared.materialsById())));
        trace.verification = lesson.removed() > 0 ? "DELIVERED_WITH_REMOVALS" : "DELIVERED";
        // Only an answer that depends on nothing but the question and the material is shared with classmates.
        if (plan.shareable() && !prepared.skipAnswerCache()) {
            // INTEGRATION: agent B overload
            answerCacheService.storeVerifiedRagAnswerAsync(prepared.courseId(), request.classId(),
                    prepared.question(), generated, strategyIncluded ? strategyCode(plan, request) : null);
        }
        if (stream != null) {
            stream.publish(answer);
        }
        return generated;
    }

    /** Worker 1 owns the answer only: deep-study titles and sources are added from the material afterwards. */
    private String withoutWriterExtras(String body) {
        String cleaned = stage.stripSection(body, "học chuyên sâu");
        cleaned = stage.stripSection(cleaned, "học tiếp phần này");
        cleaned = stage.stripSection(cleaned, "quiz tự luyện");
        return AnswerSourceSection.remove(cleaned).trim();
    }

    static String removedNote(List<String> removed) {
        StringBuilder note = new StringBuilder("The check against COURSE MATERIAL CONTEXT removed these statements, "
                + "because the material does not state them, and too little of the answer was left:");
        removed.stream().limit(REPAIR_NOTE_ITEMS).forEach(text -> note.append("\n- ").append(
                text.length() <= REPAIR_NOTE_ITEM_CHARS ? text.strip() : text.substring(0, REPAIR_NOTE_ITEM_CHARS).strip() + "…"));
        note.append("\nDo not repeat them. State only what the material states.");
        return note.toString();
    }

    private static String strategyCode(TurnPlan plan, CourseAnswerRequest request) {
        return hasText(plan.strategyCode()) ? plan.strategyCode() : request.teachingStrategyCode();
    }

    private List<GenerationEvidence> writers() {
        return generationEvidenceLog == null ? List.of() : generationEvidenceLog.forTrace(traceService.currentTraceId());
    }

    private void progress(String step) {
        if (stream != null) {
            stream.progress(step);
        }
    }

    private static List<String> passageTexts(List<EvidenceSnapshot.Passage> passages) {
        return passages.stream().map(EvidenceSnapshot.Passage::text).toList();
    }

    private static void logTelemetry(TurnPipelineTrace trace) {
        log.info("turn_pipeline turnId={} action={} plannedBy={} verification={} writerCalls={} repairs={} "
                        + "rejectedRule={} provider={} model={} quotaGroup={} promptTokens={} countMethod={} budget={} "
                        + "dropped={} evidence={} evidenceHash={} strategyIncluded={} removedUnits={} "
                        + "probeDelivered={} probeDropped={} elapsedMs={}",
                trace.turnId(), trace.action(), trace.plannedBy(), trace.verification(), trace.writerCalls(),
                trace.repairs(), trace.rejectedRule(), trace.writerProvider(), trace.writerModel(),
                trace.quotaGroup(), trace.promptTokens(), trace.tokenCountMethod(), trace.promptBudgetTokens(),
                trace.droppedUnitIds(), trace.evidenceIds(), trace.evidenceHash(), trace.strategyIncluded(),
                trace.removedUnits(), trace.probeDelivered(), trace.probeDropped(), trace.elapsedMs());
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    /** What the turn did, collected as it runs. */
    private static final class Trace {
        private final String turnId;
        private final TurnPlan plan;
        private String provider;
        private String model;
        private String quotaGroup;
        private int promptTokens;
        private String countMethod;
        private int budget;
        private List<String> dropped = List.of();
        private List<String> evidence = List.of();
        private String evidenceHash;
        private boolean strategyIncluded;
        private String verification = "UNKNOWN";
        private int removedUnits;
        private boolean probeDelivered;
        private boolean probeDropped;
        private int writerCalls;
        private int repairs;
        private String rejectedRule;
        private long elapsedMs;

        private Trace(String turnId, TurnPlan plan) {
            this.turnId = turnId;
            this.plan = plan;
        }

        private void writer(LlmReply reply) {
            writerCalls++;
            if (reply == null) {
                return;
            }
            provider = reply.provider();
            model = reply.model();
            quotaGroup = reply.quotaGroup();
            CompiledPrompt prompt = reply.prompt();
            if (prompt != null) {
                promptTokens = prompt.tokens();
                countMethod = prompt.countMethod();
                budget = prompt.budgetTokens();
                dropped = prompt.droppedUnitIds();
                evidence = prompt.evidenceIds();
                evidenceHash = prompt.evidenceHash();
                strategyIncluded = prompt.includes(TurnContextAssembler.STRATEGY_UNIT);
            }
        }

        private TurnPipelineTrace toRecord() {
            return new TurnPipelineTrace(turnId, plan.action() == null ? null : plan.action().name(),
                    plan.plannedBy(), provider, model, quotaGroup, promptTokens, countMethod, budget, dropped,
                    evidence, evidenceHash, strategyIncluded, verification, removedUnits, probeDelivered,
                    probeDropped, writerCalls, repairs, rejectedRule, elapsedMs);
        }
    }
}
