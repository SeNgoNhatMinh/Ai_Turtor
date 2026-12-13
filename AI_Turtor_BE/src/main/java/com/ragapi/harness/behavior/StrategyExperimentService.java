package com.ragapi.harness.behavior;

import com.ragapi.harness.entity.StudentStrategyStats;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Finds, for each student, which way of explaining actually works.
 *
 * <p>Before an explanation the tutor picks one primary strategy with Thompson
 * sampling over the student's own evidence: each strategy keeps a
 * Beta(1 + correct, 1 + wrong) belief built from the understanding-check
 * answers given right after explanations in that strategy. Strategies with
 * no evidence are tried first, then the proven one is preferred while weaker
 * or less-known ones are still tried now and then, so the choice keeps
 * adapting as the student changes. The chosen strategy is stored on the
 * assistant message; grading that message's check credits the strategy.</p>
 */
@Slf4j
@Service
public class StrategyExperimentService {

    /** Strategies that shape a whole explanation (others are modes, not explanation styles). */
    static final List<TeachingStrategyCatalog> GENERAL_CANDIDATES = List.of(
            TeachingStrategyCatalog.STEP_BY_STEP,
            TeachingStrategyCatalog.VISUAL_EXAMPLES,
            TeachingStrategyCatalog.CONCRETE_TO_ABSTRACT,
            TeachingStrategyCatalog.CONCEPT_COMPARISON
    );
    /** Strategies that fit a Code Mentor answer, where the student's own code is the material. */
    static final Set<TeachingStrategyCatalog> CODE_MENTOR_STRATEGIES = Set.of(
            TeachingStrategyCatalog.STEP_BY_STEP,
            TeachingStrategyCatalog.VISUAL_EXAMPLES,
            TeachingStrategyCatalog.CONCRETE_TO_ABSTRACT,
            TeachingStrategyCatalog.CODE_WALKTHROUGH
    );
    /** Course-code prefixes of programming courses, where reading code is a real option. */
    private static final Set<String> PROGRAMMING_PREFIXES = Set.of(
            "PRF", "PFP", "PRO", "PRJ", "PRN", "CSD", "DBI", "JPD", "SWP", "WED", "MAD", "SWD", "LAB");
    /** Below this many checks a strategy counts as "still being tried". */
    static final int CONFIDENT_CHECKS = 3;
    /** Cap the evidence so old answers do not freeze the choice forever. */
    private static final int MAX_EVIDENCE = 30;

    private final MongoTemplate mongoTemplate;
    private final Random random;

    @Autowired
    public StrategyExperimentService(MongoTemplate mongoTemplate) {
        this(mongoTemplate, new Random());
    }

    StrategyExperimentService(MongoTemplate mongoTemplate, Random random) {
        this.mongoTemplate = mongoTemplate;
        this.random = random;
    }

    /** One strategy chosen for one explanation, with the student-facing reason. */
    public record StrategyChoice(String code, String name, boolean exploring, String reason, String instruction) {
    }

    /** Evidence for one strategy, for the student and teacher views. */
    public record StrategyEvidence(String code, String name, long uses, long checks, long correct,
                                   Integer successPercent, boolean best) {
    }

    public record StrategySummary(String studentId, String courseId, List<StrategyEvidence> strategies,
                                  String bestCode, String bestName, long totalChecks) {
    }

    // ------------------------------------------------------------------ choose

    public StrategyChoice choose(String studentId, String courseId) {
        return choose(studentId, courseId, candidatesFor(courseId));
    }

    /**
     * Strategy for a course answer to {@code question}. Code walkthrough is offered only when the
     * question is about code: a DBI202 overview question was "taught" as a code walkthrough.
     */
    public StrategyChoice choose(String studentId, String courseId, String question) {
        List<TeachingStrategyCatalog> candidates = asksAboutCode(question)
                ? candidatesFor(courseId)
                : candidatesFor(courseId).stream()
                        .filter(strategy -> strategy != TeachingStrategyCatalog.CODE_WALKTHROUGH)
                        .toList();
        return choose(studentId, courseId, candidates);
    }

    private static final java.util.regex.Pattern CALL_OR_INLINE_CODE =
            java.util.regex.Pattern.compile("`[^`]+`|[A-Za-z_][\\w.]*\\(\\)");
    /** Accent-free phrases of a question about code; "hàm" is left out ("phụ thuộc hàm" is theory). */
    private static final List<String> CODE_WORDS = List.of(
            "code", "ma nguon", "doan ma", "cau lenh", "cu phap", "syntax", "query", "truy van", "sql");

    static boolean asksAboutCode(String question) {
        if (question == null || question.isBlank()) {
            return false;
        }
        if (CALL_OR_INLINE_CODE.matcher(question).find()) {
            return true;
        }
        String plain = com.ragapi.harness.util.TechnicalIntentDetector.normalize(question);
        if (com.ragapi.harness.util.TechnicalIntentDetector.containsCodeSyntax(plain)) {
            return true;
        }
        return CODE_WORDS.stream().anyMatch(word ->
                java.util.regex.Pattern.compile("(?<![a-z])" + java.util.regex.Pattern.quote(word) + "(?![a-z])")
                        .matcher(plain).find());
    }

    /**
     * Strategy for a Code Mentor answer. Uses the same per-student evidence as
     * course answers, limited to strategies that fit explaining code and shown
     * in the course's strategy table.
     */
    public StrategyChoice chooseForCode(String studentId, String courseId) {
        return choose(studentId, courseId, codeMentorCandidatesFor(courseId));
    }

    static List<TeachingStrategyCatalog> codeMentorCandidatesFor(String courseId) {
        List<TeachingStrategyCatalog> candidates = candidatesFor(courseId).stream()
                .filter(CODE_MENTOR_STRATEGIES::contains)
                .toList();
        return candidates.isEmpty() ? List.of(TeachingStrategyCatalog.STEP_BY_STEP) : candidates;
    }

    private StrategyChoice choose(String studentId, String courseId, List<TeachingStrategyCatalog> candidates) {
        if (isBlank(studentId) || isBlank(courseId)) {
            return null;
        }
        Map<String, StudentStrategyStats> stats = statsByCode(studentId.trim(), courseId.trim());
        // Not counted here: a use is recorded only for an answer actually written in the strategy.
        return choose(candidates, stats, random);
    }

    static List<TeachingStrategyCatalog> candidatesFor(String courseId) {
        List<TeachingStrategyCatalog> candidates = new ArrayList<>(GENERAL_CANDIDATES);
        String prefix = courseId == null ? "" : courseId.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z].*$", "");
        if (PROGRAMMING_PREFIXES.contains(prefix)) {
            candidates.add(TeachingStrategyCatalog.CODE_WALKTHROUGH);
        }
        return List.copyOf(candidates);
    }

    static StrategyChoice choose(List<TeachingStrategyCatalog> candidates,
                                 Map<String, StudentStrategyStats> stats,
                                 Random random) {
        // 1. Never-tried strategies first, least-used first, in catalog order.
        TeachingStrategyCatalog untried = candidates.stream()
                .filter(strategy -> checksOf(stats.get(strategy.code())) == 0)
                .min(Comparator.comparingLong(strategy -> usesOf(stats.get(strategy.code()))))
                .orElse(null);
        if (untried != null && usesOf(stats.get(untried.code())) < 2) {
            return new StrategyChoice(untried.code(), untried.displayName(), true,
                    "AI đang áp dụng cách giảng này với bạn lần đầu để biết cách nào hợp với bạn nhất.",
                    untried.teachingInstruction());
        }

        // 2. Thompson sampling over every candidate's Beta belief.
        TeachingStrategyCatalog sampled = null;
        double bestSample = -1;
        for (TeachingStrategyCatalog strategy : candidates) {
            StudentStrategyStats row = stats.get(strategy.code());
            long checks = Math.min(MAX_EVIDENCE, checksOf(row));
            long correct = Math.round(checks * successRatio(row));
            double sample = sampleBeta(1 + correct, 1 + (checks - correct), random);
            if (sample > bestSample) {
                bestSample = sample;
                sampled = strategy;
            }
        }
        TeachingStrategyCatalog proven = bestByMean(candidates, stats);
        StudentStrategyStats row = stats.get(sampled.code());
        boolean exploring = sampled != proven || checksOf(row) < CONFIDENT_CHECKS;
        String evidence = checksOf(row) == 0
                ? "chưa có câu kiểm tra nào"
                : correctOf(row) + "/" + checksOf(row) + " câu kiểm tra đúng";
        String reason = exploring
                ? "AI đang áp dụng lại cách này để có thêm kết quả kiểm tra (" + evidence + ")."
                : "Cách này hiệu quả nhất với bạn: " + evidence + ".";
        return new StrategyChoice(sampled.code(), sampled.displayName(), exploring, reason,
                sampled.teachingInstruction());
    }

    private static TeachingStrategyCatalog bestByMean(List<TeachingStrategyCatalog> candidates,
                                                      Map<String, StudentStrategyStats> stats) {
        return candidates.stream()
                .max(Comparator.comparingDouble((TeachingStrategyCatalog strategy) -> posteriorMean(stats.get(strategy.code())))
                        .thenComparingLong(strategy -> checksOf(stats.get(strategy.code()))))
                .orElse(candidates.get(0));
    }

    static double posteriorMean(StudentStrategyStats row) {
        return (1.0 + correctOf(row)) / (2.0 + checksOf(row));
    }

    /** Beta(a, b) for whole-number a, b: X / (X + Y) with X ~ Gamma(a), Y ~ Gamma(b). */
    static double sampleBeta(long alpha, long beta, Random random) {
        double x = sampleGamma(alpha, random);
        double y = sampleGamma(beta, random);
        return x / (x + y);
    }

    private static double sampleGamma(long shape, Random random) {
        double sum = 0;
        for (long i = 0; i < shape; i++) {
            sum += -Math.log(1.0 - random.nextDouble());
        }
        return sum;
    }

    // ------------------------------------------------------------------ record

    /** Counts one delivered answer that was written in {@code strategyCode}. */
    public void recordUse(String studentId, String courseId, String strategyCode) {
        if (isBlank(studentId) || isBlank(courseId) || TeachingStrategyCatalog.fromCode(strategyCode).isEmpty()) {
            return;
        }
        markUsed(studentId.trim(), courseId.trim(), TeachingStrategyCatalog.fromCode(strategyCode).get().code());
    }

    /**
     * Counts a planned turn's answer for its strategy only when the strategy was selected, its
     * directive reached the prompt and the answer was delivered: a strategy cut from the prompt
     * never wrote the answer, so it gets no use and no later check credit.
     */
    public void recordUse(String studentId, String courseId, com.ragapi.harness.turn.StrategyTrace trace) {
        if (trace == null || !trace.showToStudent()) {
            return;
        }
        recordUse(studentId, courseId, trace.strategyCode());
    }

    private void markUsed(String studentId, String courseId, String strategyCode) {
        try {
            LocalDateTime now = LocalDateTime.now();
            mongoTemplate.findAndModify(
                    keyQuery(studentId, courseId, strategyCode),
                    new Update().inc("uses", 1).set("lastUsedAt", now)
                            .setOnInsert("studentId", studentId)
                            .setOnInsert("courseId", courseId)
                            .setOnInsert("strategyCode", strategyCode),
                    FindAndModifyOptions.options().upsert(true).returnNew(true),
                    StudentStrategyStats.class);
        } catch (RuntimeException error) {
            log.warn("Could not record strategy use for {}/{}: {}", studentId, courseId, error.getMessage());
        }
    }

    /** Credits one graded understanding-check answer to the strategy that explained it. */
    public void recordCheck(String studentId, String courseId, String strategyCode, boolean correct) {
        if (isBlank(studentId) || isBlank(courseId) || TeachingStrategyCatalog.fromCode(strategyCode).isEmpty()) {
            return;
        }
        try {
            String code = TeachingStrategyCatalog.fromCode(strategyCode).get().code();
            LocalDateTime now = LocalDateTime.now();
            mongoTemplate.findAndModify(
                    keyQuery(studentId.trim(), courseId.trim(), code),
                    new Update().inc("checks", 1).inc("correct", correct ? 1 : 0).set("lastCheckedAt", now)
                            .setOnInsert("studentId", studentId.trim())
                            .setOnInsert("courseId", courseId.trim())
                            .setOnInsert("strategyCode", code),
                    FindAndModifyOptions.options().upsert(true).returnNew(true),
                    StudentStrategyStats.class);
            log.info("Strategy evidence {}/{}: {} -> {}", studentId, courseId, code, correct ? "correct" : "wrong");
        } catch (RuntimeException error) {
            log.warn("Could not record strategy evidence for {}/{}: {}", studentId, courseId, error.getMessage());
        }
    }

    // ----------------------------------------------------------------- summary

    public StrategySummary summary(String studentId, String courseId) {
        if (isBlank(studentId) || isBlank(courseId)) {
            return new StrategySummary(studentId, courseId, List.of(), null, null, 0);
        }
        Map<String, StudentStrategyStats> stats = statsByCode(studentId.trim(), courseId.trim());
        return summarize(studentId.trim(), courseId.trim(), candidatesFor(courseId), stats);
    }

    static StrategySummary summarize(String studentId, String courseId,
                                     List<TeachingStrategyCatalog> candidates,
                                     Map<String, StudentStrategyStats> stats) {
        // "Best for you" needs enough checks AND a passing record: the only strategy
        // with 3 checks used to win even at 0/3 correct.
        TeachingStrategyCatalog best = candidates.stream()
                .filter(strategy -> checksOf(stats.get(strategy.code())) >= CONFIDENT_CHECKS)
                .filter(strategy -> 2L * correctOf(stats.get(strategy.code())) >= checksOf(stats.get(strategy.code())))
                .max(Comparator.comparingDouble(strategy -> posteriorMean(stats.get(strategy.code()))))
                .orElse(null);
        List<StrategyEvidence> rows = new ArrayList<>();
        long totalChecks = 0;
        for (TeachingStrategyCatalog strategy : candidates) {
            StudentStrategyStats row = stats.get(strategy.code());
            long checks = checksOf(row);
            totalChecks += checks;
            rows.add(new StrategyEvidence(strategy.code(), strategy.displayName(), usesOf(row), checks,
                    correctOf(row),
                    checks == 0 ? null : (int) Math.round(100.0 * correctOf(row) / checks),
                    strategy == best));
        }
        rows.sort(Comparator.comparing(StrategyEvidence::best).reversed()
                .thenComparing(Comparator.comparing((StrategyEvidence row) -> row.successPercent() == null ? -1 : row.successPercent()).reversed())
                .thenComparing(Comparator.comparingLong(StrategyEvidence::checks).reversed()));
        return new StrategySummary(studentId, courseId, List.copyOf(rows),
                best == null ? null : best.code(), best == null ? null : best.displayName(), totalChecks);
    }

    // ------------------------------------------------------------------ helpers

    private Map<String, StudentStrategyStats> statsByCode(String studentId, String courseId) {
        Map<String, StudentStrategyStats> byCode = new HashMap<>();
        try {
            for (StudentStrategyStats row : mongoTemplate.find(
                    Query.query(Criteria.where("studentId").is(studentId).and("courseId").is(courseId)),
                    StudentStrategyStats.class)) {
                if (row.getStrategyCode() != null) byCode.put(row.getStrategyCode(), row);
            }
        } catch (RuntimeException error) {
            log.warn("Could not read strategy evidence for {}/{}: {}", studentId, courseId, error.getMessage());
        }
        return byCode;
    }

    private static Query keyQuery(String studentId, String courseId, String strategyCode) {
        return Query.query(Criteria.where("studentId").is(studentId)
                .and("courseId").is(courseId)
                .and("strategyCode").is(strategyCode));
    }

    private static double successRatio(StudentStrategyStats row) {
        long checks = checksOf(row);
        return checks == 0 ? 0 : (double) correctOf(row) / checks;
    }

    private static long usesOf(StudentStrategyStats row) {
        return row == null ? 0 : row.getUses();
    }

    private static long checksOf(StudentStrategyStats row) {
        return row == null ? 0 : row.getChecks();
    }

    private static long correctOf(StudentStrategyStats row) {
        return row == null ? 0 : Math.min(row.getCorrect(), row.getChecks());
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
