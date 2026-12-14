package com.ragapi.harness.answer.orchestration;

import com.ragapi.harness.aiworker.AiWorkerTraceService;
import com.ragapi.harness.answer.generation.CourseAnswerGenerationService;
import com.ragapi.harness.answer.generation.TurnCallContext;
import com.ragapi.harness.answer.grounding.verification.CitationAnchorCheck;
import com.ragapi.harness.answer.grounding.verification.ContentSegmenter;
import com.ragapi.harness.answer.grounding.verification.EvidenceSnapshot;
import com.ragapi.harness.answer.grounding.verification.GenerationEvidence;
import com.ragapi.harness.answer.grounding.verification.SegmentedContent;
import com.ragapi.harness.answer.grounding.verification.UnitVerdict;
import com.ragapi.harness.answer.grounding.verification.VerificationRequest;
import com.ragapi.harness.answer.grounding.verification.VerificationUnit;
import com.ragapi.harness.model.RetrievedCourseChunk;
import com.ragapi.harness.turn.TutorAction;
import com.ragapi.harness.util.CheckerMaterialSelector;
import com.ragapi.service.llm.PrivacySanitizer;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.function.Predicate;

/**
 * Checks what the student will read against the retrieved course material, and fails closed.
 * The content is split into units (sentences, code blocks, table rows, quiz items...) with ids the
 * application assigns; the checker must judge every unit, and only units it accepted are
 * delivered. A unit it did not accept is removed by its id, together with a sentence that only
 * introduced it; a check without a complete, valid verdict delivers nothing. The lesson is checked
 * before a guided exercise is written; Worker 2's quiz and a separately written exercise are
 * checked together afterwards. Content longer than one check reads is checked in parts.
 * The trace of the lesson check also shows which evidence passages the model that wrote the lesson
 * never read (its prompt may have been shortened); that note never changes what is delivered.
 */
@Slf4j
final class GroundingReview {
    /** Acronyms, identifiers and example values must be present in the evidence as written. */
    private static final Pattern SOURCE_VALUE = Pattern.compile("[\"'“‘]([A-Z]{3,})[\"'”’]");

    enum Outcome {
        /** Deliver {@link Lesson#markdown()}: covered, with every unit the check did not accept removed. */
        DELIVER,
        /** The material does not teach what was asked. */
        NOT_COVERED,
        /** Removing the units the check did not accept left no lesson to teach. */
        NO_TEACHABLE_BODY,
        /** The check gave no complete, valid verdict, even after its retry. */
        CHECK_FAILED
    }

    /**
     * {@code cited}: the evidence passages the check cited for the units that are delivered, in
     * evidence order; {@code evidenceFingerprints}: the material each part of the check read;
     * {@code falsePremise}: the question takes for granted something the material does not state.
     */
    record Lesson(Outcome outcome, String markdown, int removed, List<EvidenceSnapshot.Passage> cited,
                  List<String> evidenceFingerprints, boolean falsePremise) {
        Lesson(Outcome outcome, String markdown, int removed, List<EvidenceSnapshot.Passage> cited,
               List<String> evidenceFingerprints) {
            this(outcome, markdown, removed, cited, evidenceFingerprints, false);
        }

        Lesson(Outcome outcome, String markdown, int removed) {
            this(outcome, markdown, removed, List.of(), List.of());
        }
    }

    /**
     * The supplementary parts that passed the check; a part that did not pass is null.
     * {@code cited}: the evidence passages the check cited for the parts that are delivered.
     */
    record Supplement(String practice, String quiz, String deepStudy, List<EvidenceSnapshot.Passage> cited,
                      List<String> evidenceFingerprints) {
        static final Supplement EMPTY = new Supplement(null, null, null, List.of(), List.of());
    }

    /**
     * A planned turn's answer and its one probe question, checked in the same call.
     * {@code probe}: the probe to deliver, null when there was none or the check did not accept it;
     * {@code probeDropped}: a probe was written and is not delivered; {@code rejectedTexts}: the answer
     * statements the check did not accept, for the one repair request.
     */
    record CheckedTurn(Lesson lesson, String probe, boolean probeDropped, List<String> rejectedTexts) {
    }

    private enum Status { CHECKED, NOT_COVERED, PEDAGOGY_INCOMPLETE, FAILED }

    /**
     * What the checks of one piece of content concluded. {@code rejected}: units not to deliver;
     * {@code support}: for each accepted unit with a supported claim, the passages it was judged against;
     * {@code read}: for the same units, every passage the check read with them.
     */
    private record Verification(Status status, Set<String> rejected,
                                Map<String, List<EvidenceSnapshot.Passage>> support,
                                Map<String, List<EvidenceSnapshot.Passage>> read, List<String> fingerprints,
                                boolean falsePremise) {
        static Verification of(Status status) {
            return new Verification(status, Set.of(), Map.of(), Map.of(), List.of(), false);
        }

        /** The passages cited for the given units, each once, in the order first cited. */
        List<EvidenceSnapshot.Passage> citedFor(List<String> unitIds) {
            Map<String, EvidenceSnapshot.Passage> cited = new LinkedHashMap<>();
            for (String unitId : unitIds) {
                for (EvidenceSnapshot.Passage passage : support.getOrDefault(unitId, List.of())) {
                    cited.putIfAbsent(passage.text(), passage);
                }
            }
            return List.copyOf(cited.values());
        }
    }

    private final CourseAnswerGenerationService generationService;
    private final AiWorkerTraceService traceService;
    /** What the calls that wrote the lesson read, for the trace; empty when it was not recorded. */
    private final List<GenerationEvidence> generations;
    /** Set for a planned turn: its checks carry the turn id, an output budget and the deadline. */
    private final TurnCallContext callContext;

    GroundingReview(CourseAnswerGenerationService generationService, AiWorkerTraceService traceService) {
        this(generationService, traceService, List.of());
    }

    GroundingReview(CourseAnswerGenerationService generationService, AiWorkerTraceService traceService,
                    List<GenerationEvidence> generations) {
        this(generationService, traceService, generations, null);
    }

    /** {@code callContext}: a planned turn's checks are reviewer calls with its id, budget and deadline. */
    GroundingReview(CourseAnswerGenerationService generationService, AiWorkerTraceService traceService,
                    List<GenerationEvidence> generations, TurnCallContext callContext) {
        this.generationService = generationService;
        this.traceService = traceService;
        this.generations = generations == null ? List.of() : List.copyOf(generations);
        this.callContext = callContext;
    }

    Lesson reviewLesson(String lesson, CourseAnswerPreparation prepared, Predicate<String> teachable) {
        SegmentedContent content = new ContentSegmenter().lesson(lesson);
        Verification verification = verify(content.units(), prepared, true, true,
                "grounding-check", "Kiểm tra câu trả lời bám tài liệu");
        return lessonOutcome(lesson, content, verification, prepared, teachable, true,
                content.units().size(), List.of());
    }

    /**
     * Checks a planned turn's answer and its probe question in one call: the probe's units join the
     * answer's batch. Removing an answer unit follows {@link #reviewLesson}; a probe the check did not
     * accept is dropped and the answer is kept. Only the first probe item is checked or delivered.
     * {@code assessCoverage}: ask whether the material teaches what was asked (lesson-shaped actions);
     * a hint or a diagnostic question is judged unit by unit only.
     */
    CheckedTurn reviewLessonWithProbe(String lesson, String probe, CourseAnswerPreparation prepared,
                                      Predicate<String> teachable, boolean assessCoverage) {
        ContentSegmenter segmenter = new ContentSegmenter();
        SegmentedContent content = segmenter.lesson(lesson);
        List<VerificationUnit> probeItems = hasText(probe) ? segmenter.quizItems(probe) : List.of();
        VerificationUnit probeUnit = probeItems.isEmpty() ? null : probeItems.get(0);
        if (probeItems.size() > 1) {
            log.warn("Worker 1 wrote {} probe items; only the first is checked", probeItems.size());
        }
        List<VerificationUnit> units = new ArrayList<>(content.units());
        if (probeUnit != null) {
            units.add(probeUnit);
        }
        Verification verification = verify(units, prepared, assessCoverage, true,
                "grounding-check", "Kiểm tra câu trả lời và câu hỏi kiểm tra bám tài liệu");
        boolean probeKept = probeUnit != null && verification.status() == Status.CHECKED
                && !verification.rejected().contains(probeUnit.id());
        Lesson checked = lessonOutcome(lesson, content, verification, prepared, teachable, assessCoverage, units.size(),
                probeKept ? List.of(probeUnit.id()) : List.of());
        boolean delivered = checked.outcome() == Outcome.DELIVER;
        if (probeUnit != null) {
            traceService.recordOutput(traceService.currentTraceId(), "grounding-outcome-probe",
                    "Kết quả kiểm tra câu hỏi kiểm tra", "VERIFY_GROUNDING",
                    "{\"part\":\"probe\",\"unit\":\"" + probeUnit.id() + "\",\"kept\":" + (probeKept && delivered) + "}",
                    null);
        }
        List<String> rejectedTexts = content.units().stream()
                .filter(unit -> verification.rejected().contains(unit.id()))
                .map(VerificationUnit::text)
                .toList();
        return new CheckedTurn(checked, probeKept && delivered ? probeUnit.text() : null,
                probeUnit != null && !(probeKept && delivered), rejectedTexts);
    }

    /**
     * What one check of a lesson's units decided. {@code extraDelivered}: ids of units checked with the
     * lesson and delivered after it (a planned turn's probe), whose cited passages count as the lesson's.
     */
    private Lesson lessonOutcome(String lesson, SegmentedContent content, Verification verification,
                                 CourseAnswerPreparation prepared, Predicate<String> teachable, boolean lessonShaped, int units,
                                 List<String> extraDelivered) {
        if (verification.status() == Status.FAILED) {
            return recordOutcome(new Lesson(Outcome.CHECK_FAILED, lesson, 0), units, Set.of());
        }
        if (verification.status() == Status.NOT_COVERED) {
            return recordOutcome(new Lesson(Outcome.NOT_COVERED, lesson, 0), units, Set.of());
        }
        if (verification.status() == Status.PEDAGOGY_INCOMPLETE) {
            return recordOutcome(new Lesson(Outcome.NO_TEACHABLE_BODY, lesson, 0), units, Set.of());
        }
        if (lessonShaped && supportedUnitsLookUnrelated(content, verification)) {
            log.warn("Grounding check accepted units whose technical terms the material never uses; not covered");
            return recordOutcome(new Lesson(Outcome.NOT_COVERED, lesson, 0), units, Set.of());
        }
        Set<String> lessonIds = new LinkedHashSet<>();
        content.units().forEach(unit -> lessonIds.add(unit.id()));
        Set<String> rejectedInLesson = new LinkedHashSet<>(verification.rejected());
        rejectedInLesson.retainAll(lessonIds);
        Set<String> removed = content.withDependents(rejectedInLesson);
        List<String> delivered = new ArrayList<>(content.units().stream()
                .map(VerificationUnit::id)
                .filter(id -> !removed.contains(id))
                .toList());
        delivered.addAll(extraDelivered);
        List<EvidenceSnapshot.Passage> cited = verification.citedFor(delivered);
        if (removed.isEmpty()) {
            return recordOutcome(new Lesson(Outcome.DELIVER, lesson, 0, cited, verification.fingerprints(),
                    verification.falsePremise()), units, removed);
        }
        String kept = content.without(removed);
        log.warn("Grounding check removed {} of {} unit(s): {}", removed.size(), content.units().size(), removed);
        if (!teachable.test(kept)) {
            return recordOutcome(new Lesson(Outcome.NO_TEACHABLE_BODY, kept, removed.size()), units, removed);
        }
        if (lessonShaped && requiresPedagogy(prepared)) {
            // The first pedagogy verdict describes the draft, not the text left after removals.
            // Check the exact surviving lesson again; a missing foundation must not be published.
            SegmentedContent finalContent = new ContentSegmenter().lesson(kept);
            Verification finalCheck = verify(finalContent.units(), prepared, true, true,
                    "grounding-check-final", "Final lesson completeness check");
            if (finalCheck.status() != Status.CHECKED || !finalCheck.rejected().isEmpty()) {
                return recordOutcome(new Lesson(finalCheck.status() == Status.FAILED
                        ? Outcome.CHECK_FAILED : Outcome.NO_TEACHABLE_BODY, kept, removed.size()), units, removed);
            }
            cited = finalCheck.citedFor(finalContent.units().stream().map(VerificationUnit::id).toList());
            return recordOutcome(new Lesson(Outcome.DELIVER, kept, removed.size(), cited,
                    finalCheck.fingerprints(), finalCheck.falsePremise()), units, removed);
        }
        return recordOutcome(new Lesson(Outcome.DELIVER, kept, removed.size(), cited, verification.fingerprints(),
                verification.falsePremise()), units, removed);
    }

    /** The model-free cross-check of the checker's citations ({@link CitationAnchorCheck}). */
    private static boolean supportedUnitsLookUnrelated(SegmentedContent content, Verification verification) {
        List<CitationAnchorCheck.CheckedUnit> checked = new ArrayList<>();
        for (VerificationUnit unit : content.units()) {
            List<EvidenceSnapshot.Passage> passages = verification.read().get(unit.id());
            if (passages != null && !passages.isEmpty()) {
                checked.add(new CitationAnchorCheck.CheckedUnit(unit.text(),
                        passages.stream().map(EvidenceSnapshot.Passage::text).toList()));
            }
        }
        return CitationAnchorCheck.lessonLooksUnrelated(checked);
    }

    /**
     * What the check decided for the lesson, as one trace event the trace view summarises: the
     * outcome, how many units were checked, and which were removed (with the units that depend on them).
     */
    private Lesson recordOutcome(Lesson lesson, int units, Set<String> removed) {
        traceService.recordOutput(traceService.currentTraceId(), "grounding-outcome",
                "Kết quả kiểm tra bám tài liệu", "VERIFY_GROUNDING",
                "{\"part\":\"lesson\",\"outcome\":\"" + lesson.outcome() + "\",\"units\":" + units
                        + ",\"removed\":[" + removed.stream().map(id -> "\"" + id + "\"")
                        .collect(java.util.stream.Collectors.joining(",")) + "]}", null);
        return lesson;
    }

    /**
     * Reject unsupported quiz items and topics individually; the remaining quiz items are
     * renumbered, and the quiz is dropped only when none of its items is supported. Each item
     * carries its own answer key, so removing one does not shift another's answer. The exercise
     * is kept or dropped whole. A batch without a valid verdict delivers none of its activities.
     */
    Supplement reviewSupplement(String practice, String quiz, CourseAnswerPreparation prepared) {
        return reviewSupplement(practice, quiz, "", prepared);
    }

    Supplement reviewSupplement(String practice, String quiz, String deepStudy, CourseAnswerPreparation prepared) {
        boolean hasPractice = hasText(practice);
        boolean hasQuiz = hasText(quiz);
        if (!hasPractice && !hasQuiz && !hasText(deepStudy)) {
            return Supplement.EMPTY;
        }
        ContentSegmenter segmenter = new ContentSegmenter();
        VerificationUnit exercise = hasPractice ? segmenter.exercise(practice) : null;
        List<VerificationUnit> quizItems = hasQuiz ? segmenter.quizItems(quiz) : List.of();
        List<VerificationUnit> topics = segmenter.studyTopics(deepStudy);
        List<VerificationUnit> units = new ArrayList<>();
        if (exercise != null) {
            units.add(exercise);
        }
        units.addAll(quizItems);
        units.addAll(topics);
        Verification verification = verify(units, prepared, false, false,
                "grounding-check-supplement", "Kiểm tra quiz, bài tập và chủ đề học tiếp");
        if (verification.status() != Status.CHECKED) {
            log.warn("Supplement grounding check ended {}; dropping generated activities", verification.status());
            return Supplement.EMPTY;
        }
        boolean dropPractice = exercise != null && verification.rejected().contains(exercise.id());
        List<VerificationUnit> supportedQuizItems = quizItems.stream()
                .filter(item -> !verification.rejected().contains(item.id())).toList();
        int droppedQuizItems = quizItems.size() - supportedQuizItems.size();
        boolean dropQuiz = hasQuiz && supportedQuizItems.isEmpty();
        if (dropPractice || droppedQuizItems > 0) {
            log.warn("Grounding check dropped unsupported content: quizItems={}/{}, quiz={}, writtenPractice={}",
                    droppedQuizItems, quizItems.size(), dropQuiz, dropPractice);
        }
        List<String> delivered = new ArrayList<>();
        if (exercise != null && !dropPractice) {
            delivered.add(exercise.id());
        }
        supportedQuizItems.forEach(item -> delivered.add(item.id()));
        String deliveredQuiz = dropQuiz ? null
                : droppedQuizItems == 0 ? quiz : renumberQuizItems(supportedQuizItems);
        List<VerificationUnit> supportedTopics = topics.stream()
                .filter(topic -> !verification.rejected().contains(topic.id())).toList();
        supportedTopics.forEach(topic -> delivered.add(topic.id()));
        String verifiedTopics = supportedTopics.stream().map(VerificationUnit::text)
                .collect(java.util.stream.Collectors.joining("\n"));
        return new Supplement(dropPractice ? null : practice, deliveredQuiz, verifiedTopics,
                verification.citedFor(delivered), verification.fingerprints());
    }

    /** The first "Q<n>." or "Câu <n>." label of an item, after any heading or bold markers. */
    private static final java.util.regex.Pattern QUIZ_ITEM_LABEL = java.util.regex.Pattern.compile(
            "(?iu)(?<![\\p{L}\\p{N}])(Q|Câu[ \\t]*)\\d+(?=[ \\t]*[.:)])");

    /** Joins the kept quiz items and numbers them 1..n again, so no gap shows where one was removed. */
    static String renumberQuizItems(List<VerificationUnit> items) {
        StringBuilder quiz = new StringBuilder();
        for (int index = 0; index < items.size(); index++) {
            String number = String.valueOf(index + 1);
            String item = QUIZ_ITEM_LABEL.matcher(items.get(index).text())
                    .replaceFirst(match -> java.util.regex.Matcher.quoteReplacement(match.group(1) + number));
            if (quiz.length() > 0) {
                quiz.append("\n\n");
            }
            quiz.append(item);
        }
        return quiz.toString();
    }

    /**
     * Checks every unit, in parts that fit one check. Coverage is asked in the first part only;
     * every part must return a complete, valid verdict, or the whole check fails. A unit too long
     * for any check is rejected without being sent.
     */
    private Verification verify(List<VerificationUnit> units, CourseAnswerPreparation prepared,
                                boolean assessCoverage, boolean writtenFromPrompt,
                                String traceKey, String traceLabel) {
        Set<String> rejected = new LinkedHashSet<>();
        Map<String, List<EvidenceSnapshot.Passage>> support = new LinkedHashMap<>();
        Map<String, List<EvidenceSnapshot.Passage>> read = new LinkedHashMap<>();
        List<String> fingerprints = new ArrayList<>();
        boolean falsePremise = false;
        List<VerificationUnit> checkable = new ArrayList<>();
        for (VerificationUnit unit : units) {
            if (unit.render().length() > CourseAnswerGenerationService.VERIFY_ANSWER_CHARS) {
                log.warn("Unit {} ({} chars) is too long for one grounding check and is not delivered",
                        unit.id(), unit.text().length());
                rejected.add(unit.id());
            } else {
                checkable.add(unit);
            }
        }
        List<List<VerificationUnit>> parts = parts(checkable, CourseAnswerGenerationService.VERIFY_ANSWER_CHARS);
        if (parts.isEmpty()) {
            log.warn("Grounding check had no unit it could check; nothing unchecked is delivered");
            return Verification.of(Status.FAILED);
        }
        for (int index = 0; index < parts.size(); index++) {
            String key = index == 0 ? traceKey : traceKey + "-" + (index + 1);
            VerificationRequest request = request(parts.get(index), prepared, assessCoverage && index == 0,
                    writtenFromPrompt ? generations : List.of());
            Set<String> unread = writtenFromPrompt && !generations.isEmpty()
                    ? GenerationEvidence.unread(request.evidence(), generations) : null;
            recordEvidence(key, request.evidence(), prepared, writtenFromPrompt, unread);
            UnitVerdict verdict = callContext == null
                    ? generationService.verifyUnits(request)
                    : generationService.verifyUnits(request, callContext);
            if (verdict == null || !verdict.valid()) {
                recordVerdict(key, traceLabel, request, "FAILED: " + (verdict == null ? "no verdict" : verdict.problem())
                        + "\n" + (verdict == null || verdict.raw() == null ? "" : verdict.raw()));
                log.warn("Grounding check gave no complete, valid verdict after its retry; nothing unchecked is delivered");
                return Verification.of(Status.FAILED);
            }
            recordVerdict(key, traceLabel, request, verdict.raw()
                    + (writtenFromPrompt ? writerNote(request, verdict, unread) : ""));
            if (request.assessCoverage() && verdict.coverage() == UnitVerdict.Coverage.NOT_COVERED) {
                return Verification.of(Status.NOT_COVERED);
            }
            if (request.assessPedagogy() && !verdict.pedagogicallyComplete()) {
                log.warn("Grounded lesson lacks foundational teaching or coherent concept order");
                return Verification.of(Status.PEDAGOGY_INCOMPLETE);
            }
            if (request.assessCoverage() && verdict.coverage() == UnitVerdict.Coverage.COVERED_FALSE_PREMISE) {
                falsePremise = true;
            }
            fingerprints.add(request.evidence().fingerprint());
            for (VerificationUnit unit : request.units()) {
                if (!verdict.accepts(unit) || !maskedValuesInMaterial(unit, request.evidence())
                        || !sourceValuesInMaterial(unit, request.evidence())) {
                    rejected.add(unit.id());
                    continue;
                }
                UnitVerdict.UnitResult result = verdict.results().get(unit.id());
                if (result != null && result.support() == UnitVerdict.Support.SUPPORTED) {
                    if (unread != null && unread.containsAll(result.evidenceIds())) {
                        // The validator may read more material than the generator did.
                        // A source the generator never saw cannot ground its claim.
                        rejected.add(unit.id());
                        continue;
                    }
                    support.put(unit.id(), request.evidence().passages().stream()
                            .filter(passage -> result.evidenceIds().contains(passage.id()))
                            .toList());
                    read.put(unit.id(), request.evidence().passages());
                }
            }
        }
        return new Verification(Status.CHECKED, rejected, support, read, List.copyOf(fingerprints), falsePremise);
    }

    /**
     * The check prompt is privacy-sanitized, so the checker saw an IP address, e-mail or ID only as
     * a placeholder and could not tell two of them apart. Such a value is accepted only when it
     * appears exactly in the material the check read.
     */
    private static boolean maskedValuesInMaterial(VerificationUnit unit, EvidenceSnapshot evidence) {
        for (String value : PrivacySanitizer.maskedValues(unit.text())) {
            if (evidence.passages().stream().noneMatch(passage -> passage.text()
                    .toLowerCase(Locale.ROOT).contains(value.toLowerCase(Locale.ROOT)))) {
                log.warn("Unit {} names a value the check saw only masked and the material does not contain",
                        unit.id());
                return false;
            }
        }
        return true;
    }

    private static boolean sourceValuesInMaterial(VerificationUnit unit, EvidenceSnapshot evidence) {
        Matcher values = SOURCE_VALUE.matcher(unit.text());
        while (values.find()) {
            String value = values.group(1);
            if (!evidence.contains(value)) {
                log.warn("Unit {} introduced a named value absent from the source evidence", unit.id());
                return false;
            }
        }
        return true;
    }

    private static VerificationRequest request(List<VerificationUnit> part, CourseAnswerPreparation prepared,
                                               boolean assessCoverage, List<GenerationEvidence> generations) {
        List<String> blocks = checkerBlocks(prepared, VerificationRequest.render(part));
        if (prepared.chunks() != null && !prepared.chunks().isEmpty()
                && !generations.isEmpty() && generations.stream().anyMatch(GenerationEvidence::hasMaterial)) {
            // A verifier must not use a passage the writer never received to certify its text.
            // Keep complete passages only, so citations also resolve against actual writer evidence.
            blocks = blocks.stream().filter(block -> generations.stream()
                    .anyMatch(generation -> generation.hasMaterial()
                            && generation.read(new EvidenceSnapshot.Passage("writer", block))))
                    .toList();
        }
        EvidenceSnapshot evidence = EvidenceSnapshot.ofBlocks(blocks);
        boolean assessPedagogy = assessCoverage && requiresPedagogy(prepared);
        return new VerificationRequest(prepared.question(), evidence, part, assessCoverage, assessPedagogy);
    }

    private static boolean requiresPedagogy(CourseAnswerPreparation prepared) {
        if (prepared.request() == null) return false;
        var plan = prepared.request().turnPlan();
        return plan != null ? plan.action() == TutorAction.TEACH_LESSON
                : "LESSON_TEACH".equalsIgnoreCase(prepared.request().teachingMode())
                || "LESSON_DEEP_PATH".equalsIgnoreCase(prepared.request().teachingMode());
    }

    /**
     * Which material, by fingerprint, the check read, so the trace shows what the verdict cites;
     * for the lesson, also which of its passages the lesson's writer never read.
     */
    private void recordEvidence(String key, EvidenceSnapshot evidence, CourseAnswerPreparation prepared,
                                boolean writtenFromPrompt, Set<String> unread) {
        String writer = !writtenFromPrompt ? ""
                : unread == null ? "; chưa ghi được tài liệu mô hình viết bài đã đọc"
                : unread.isEmpty() ? "; mô hình viết bài đã đọc mọi đoạn"
                : "; mô hình viết bài không đọc " + String.join(", ", unread);
        traceService.recordOutput(traceService.currentTraceId(), key + "-material",
                "Tài liệu dùng để kiểm tra (" + (prepared.chunks() == null ? 0 : prepared.chunks().size())
                        + " đoạn truy xuất; " + evidence.passages().size() + " đoạn bằng chứng E1–E"
                        + evidence.passages().size() + "; sha256 " + evidence.fingerprint() + writer + ")",
                "VERIFY_GROUNDING", evidence.render(), null);
    }

    /**
     * The writer's material next to the verdict: a unit supported only by passages the writer never
     * read was not taken from the material it was given, even though the material does support it.
     */
    private String writerNote(VerificationRequest request, UnitVerdict verdict, Set<String> unread) {
        StringBuilder note = new StringBuilder("\n\n--- material the lesson was written from ---\n");
        if (unread == null) {
            return note.append("not recorded").toString();
        }
        generations.forEach(generation -> note.append(generation.summary()).append('\n'));
        note.append("evidence passages the writer did not read: ")
                .append(unread.isEmpty() ? "none" : String.join(", ", unread));
        List<String> unreadOnly = new ArrayList<>();
        for (VerificationUnit unit : request.units()) {
            UnitVerdict.UnitResult result = verdict.results().get(unit.id());
            if (result != null && result.support() == UnitVerdict.Support.SUPPORTED
                    && !result.evidenceIds().isEmpty() && unread.containsAll(result.evidenceIds())) {
                unreadOnly.add(unit.id() + " (" + String.join(", ", result.evidenceIds()) + ")");
            }
        }
        if (!unreadOnly.isEmpty()) {
            log.info("Grounding check: {} unit(s) are supported only by passages the writer did not read",
                    unreadOnly.size());
            note.append("\nunits supported only by passages the writer did not read: ")
                    .append(String.join(", ", unreadOnly));
        }
        return note.toString();
    }

    private void recordVerdict(String key, String label, VerificationRequest request, String outcome) {
        traceService.recordOutput(traceService.currentTraceId(), key, label, "VERIFY_GROUNDING",
                request.renderUnits() + "\n\n--- verdict (evidence sha256 " + request.evidence().fingerprint()
                        + ") ---\n" + outcome, null);
    }

    /** Consecutive units grouped into parts of at most {@code max} rendered characters; a unit is never split. */
    static List<List<VerificationUnit>> parts(List<VerificationUnit> units, int max) {
        List<List<VerificationUnit>> parts = new ArrayList<>();
        List<VerificationUnit> current = new ArrayList<>();
        int length = 0;
        for (VerificationUnit unit : units) {
            int size = unit.render().length() + 1;
            if (!current.isEmpty() && length + size > max) {
                parts.add(current);
                current = new ArrayList<>();
                length = 0;
            }
            current.add(unit);
            length += size;
        }
        if (!current.isEmpty()) {
            parts.add(current);
        }
        return parts;
    }

    /**
     * The material the grounding checker reads: the whole context Worker 1 was given when it fits
     * the checker's budget. Only a longer context is reduced to the retrieved passages (or its
     * paragraphs) that share the most words with the content. Selecting passages for a context that
     * fits once gave the checker JSPX passages for a Servlet lesson, and it found the lesson "not covered".
     */
    static String checkerMaterial(CourseAnswerPreparation prepared, String content) {
        return String.join("\n", checkerBlocks(prepared, content));
    }

    /**
     * {@link #checkerMaterial} in blocks, one per retrieved chunk (and one for anything placed before
     * the chunks, such as a teacher's draft note), so that no evidence passage spans two chunks.
     */
    static List<String> checkerBlocks(CourseAnswerPreparation prepared, String content) {
        String context = prepared.context();
        List<String> chunkTexts = prepared.chunks() == null ? List.of() : prepared.chunks().stream()
                .map(RetrievedCourseChunk::content)
                .filter(GroundingReview::hasText)
                .toList();
        if (hasText(context) && context.strip().length() <= CourseAnswerGenerationService.VERIFY_CONTEXT_CHARS) {
            return contextBlocks(context, prepared.chunks());
        }
        List<String> passages = chunkTexts.stream().distinct().toList();
        if (passages.isEmpty() && context != null) {
            passages = List.of(context.split("\\n\\s*\\n"));
        }
        List<String> selected = CheckerMaterialSelector.selectPassages(passages, content, prepared.question(),
                CourseAnswerGenerationService.VERIFY_CONTEXT_CHARS);
        return selected.isEmpty() ? (context == null ? List.of() : List.of(context)) : selected;
    }

    /**
     * The context split back into its chunks: it is the chunk texts joined by line breaks, possibly
     * after a prefix. A context built any other way is kept as one block.
     */
    private static List<String> contextBlocks(String context, List<RetrievedCourseChunk> chunks) {
        if (chunks == null || chunks.isEmpty()) {
            return List.of(context.strip());
        }
        String joined = String.join("\n", chunks.stream().map(RetrievedCourseChunk::content).toList());
        if (joined.isEmpty() || !context.endsWith(joined)) {
            return List.of(context.strip());
        }
        List<String> blocks = new ArrayList<>();
        String prefix = context.substring(0, context.length() - joined.length());
        if (hasText(prefix)) {
            blocks.add(prefix.strip());
        }
        chunks.stream().map(RetrievedCourseChunk::content).filter(GroundingReview::hasText).forEach(blocks::add);
        return blocks;
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
