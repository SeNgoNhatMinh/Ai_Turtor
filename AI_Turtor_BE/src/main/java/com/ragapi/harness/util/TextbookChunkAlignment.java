package com.ragapi.harness.util;
import com.ragapi.util.TextSanitizer;

import com.ragapi.harness.model.RetrievedCourseChunk;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Keeps textbook chunks that actually mention the student's terms ahead of
 * semantically nearby but off-target chapters (for example JSP tag-handler
 * pages when the student asked "jsp là gì").
 */
public final class TextbookChunkAlignment {

    private static final Set<String> STOP_WORDS = Set.of(
            "la", "gi", "gì", "cua", "của", "cho", "em", "anh", "chi", "chị",
            "the", "thế", "nao", "nào", "hay", "giai", "giải", "thich", "thích",
            "explain", "what", "is", "a", "an", "and", "or", "in", "on",
            "of", "to", "with", "about", "please", "help", "especially",
            "using", "only", "course", "material", "materials",
            "when", "where", "why", "how", "which", "who", "does", "do", "did",
            "called", "used", "use", "order", "each", "first", "time", "loaded"
    );
    private static final Set<String> GENERIC_TOKENS = Set.of(
            "java", "web", "page", "code", "data", "file", "system", "application",
            "programming", "computer", "software", "class", "method"
    );
    private static final Pattern FUNCTION_CALL = Pattern.compile(
            "(?<![a-z0-9_])(?:[a-z_][a-z0-9_]*\\.)?([a-z_][a-z0-9_]{2,})\\("
    );
    private static final Pattern CODE_IDENTIFIER = Pattern.compile(
            "(?iu)(?<![\\p{L}\\p{N}_])([a-z_][a-z0-9_]{2,})(?![\\p{L}\\p{N}_])"
    );

    private TextbookChunkAlignment() {
    }

    @SafeVarargs
    public static List<RetrievedCourseChunk> merge(String question, List<RetrievedCourseChunk>... lists) {
        LinkedHashMap<String, RetrievedCourseChunk> unique = new LinkedHashMap<>();
        if (lists == null) {
            return List.of();
        }
        for (List<RetrievedCourseChunk> list : lists) {
            if (list == null) {
                continue;
            }
            for (RetrievedCourseChunk chunk : list) {
                if (chunk == null || chunk.content() == null || chunk.content().isBlank()) {
                    continue;
                }
                unique.putIfAbsent(dedupeKey(chunk), chunk);
            }
        }
        return rank(question, excludeNavigation(new ArrayList<>(unique.values())));
    }

    /** Stable merge for the no-ranking pipeline: preserve branch order and only remove duplicates/navigation. */
    @SafeVarargs
    public static List<RetrievedCourseChunk> mergeDeduplicated(List<RetrievedCourseChunk>... lists) {
        LinkedHashMap<String, RetrievedCourseChunk> unique = new LinkedHashMap<>();
        if (lists == null) return List.of();
        for (List<RetrievedCourseChunk> list : lists) {
            if (list == null) continue;
            for (RetrievedCourseChunk chunk : list) {
                if (chunk == null || chunk.content() == null || chunk.content().isBlank()) continue;
                unique.putIfAbsent(dedupeKey(chunk), chunk);
            }
        }
        return excludeNavigation(new ArrayList<>(unique.values()));
    }

    /** Removes EN/VI duplicate sections while retaining a stable, query-language-aware representation. */
    @SafeVarargs
    public static List<RetrievedCourseChunk> mergeDeduplicated(
            String preferredLanguage,
            List<RetrievedCourseChunk>... lists
    ) {
        List<RetrievedCourseChunk> exact = mergeDeduplicated(lists);
        LinkedHashMap<String, RetrievedCourseChunk> selectedRepresentation = new LinkedHashMap<>();
        for (RetrievedCourseChunk chunk : exact) {
            String scope = semanticScope(chunk);
            if (scope == null || chunk.language() == null || chunk.language().isBlank()) {
                continue;
            }
            RetrievedCourseChunk current = selectedRepresentation.get(scope);
            if (current == null || preferRepresentation(chunk, current, preferredLanguage)) {
                selectedRepresentation.put(scope, chunk);
            }
        }
        List<RetrievedCourseChunk> result = new ArrayList<>();
        for (RetrievedCourseChunk chunk : exact) {
            String scope = semanticScope(chunk);
            if (scope == null || chunk.language() == null || chunk.language().isBlank()) {
                result.add(chunk);
                continue;
            }
            RetrievedCourseChunk selected = selectedRepresentation.get(scope);
            if (selected != null && selected.language().equalsIgnoreCase(chunk.language())) {
                result.add(chunk);
            }
        }
        return result;
    }

    private static boolean preferRepresentation(
            RetrievedCourseChunk candidate,
            RetrievedCourseChunk current,
            String preferredLanguage
    ) {
        String preferred = preferredLanguage == null ? "" : preferredLanguage.toLowerCase(Locale.ROOT);
        String next = candidate.language().toLowerCase(Locale.ROOT);
        String existing = current.language() == null ? "" : current.language().toLowerCase(Locale.ROOT);
        if ("vi".equals(preferred) && !next.equals(existing)) return "vi".equals(next);
        if ("en".equals(preferred) && !next.equals(existing)) return "en".equals(next);
        double nextScore = normalizedRetrievalScore(candidate.score());
        double existingScore = normalizedRetrievalScore(current.score());
        if (nextScore != existingScore) return nextScore > existingScore;
        return "en".equals(next) && !"en".equals(existing);
    }

    private static String semanticScope(RetrievedCourseChunk chunk) {
        if (chunk.materialId() == null || chunk.materialId().isBlank()) return null;
        if (chunk.sectionId() != null && !chunk.sectionId().isBlank()) {
            return "scope|" + chunk.materialId() + '|' + blankToEmpty(chunk.chapterId()) + '|' + chunk.sectionId();
        }
        return null;
    }

    public static List<RetrievedCourseChunk> rank(String question, List<RetrievedCourseChunk> chunks) {
        if (chunks == null || chunks.size() <= 1) {
            return chunks == null ? List.of() : chunks;
        }
        List<String> tokens = distinctiveTokens(question);
        boolean definition = isDefinitionQuestion(question);
        return chunks.stream()
                .sorted(Comparator
                        .comparing((RetrievedCourseChunk chunk) -> alignmentScore(question, chunk, tokens, definition))
                        .reversed()
                        .thenComparing(chunk -> normalizedRetrievalScore(chunk.score()), Comparator.reverseOrder()))
                .toList();
    }

    public static List<RetrievedCourseChunk> excludeNavigation(List<RetrievedCourseChunk> chunks) {
        if (chunks == null || chunks.size() <= 1) {
            return chunks == null ? List.of() : chunks;
        }
        List<RetrievedCourseChunk> learningChunks = chunks.stream()
                .filter(chunk -> !isLikelyNavigationChunk(chunk))
                .toList();
        return learningChunks.isEmpty() ? chunks : learningChunks;
    }

    public static boolean isLikelyNavigationChunk(RetrievedCourseChunk chunk) {
        if (chunk == null) {
            return false;
        }
        if (isRecapHeading(chunk.sectionTitle()) || isRecapHeading(chunk.chapterTitle())) {
            return true;
        }
        if (isFrontMatterHeading(chunk.sectionTitle()) || isFrontMatterHeading(chunk.chapterTitle())) {
            return true;
        }
        String title = (blankToEmpty(chunk.chapterTitle()) + " " + blankToEmpty(chunk.sectionTitle())).trim();
        String normalizedTitle = TextSanitizer.normalizeAccentInsensitive(title).toLowerCase(Locale.ROOT);
        if (normalizedTitle.matches("^(contents?|table of contents|index)$")) {
            return true;
        }
        String normalizedContent = TextSanitizer.normalizeAccentInsensitive(
                chunk.content() == null ? "" : chunk.content()
        ).toLowerCase(Locale.ROOT);
        return normalizedContent.startsWith("contents ")
                && normalizedContent.matches("(?s).*(chapter\\s+\\d+|part\\s+\\d+|appendix).*")
                && normalizedContent.matches("(?s).*\\b\\d{1,3}\\b.*\\b\\d{1,3}\\b.*\\b\\d{1,3}\\b.*");
    }

    public static List<RetrievedCourseChunk> diversifyByCoverage(String question, List<RetrievedCourseChunk> chunks, int maxPromoted) {
        if (chunks == null || chunks.size() <= 1) {
            return chunks == null ? List.of() : chunks;
        }
        List<String> tokens = distinctiveTokens(question);
        if (tokens.size() <= 1) {
            return chunks;
        }

        List<RetrievedCourseChunk> remaining = new ArrayList<>(chunks);
        List<RetrievedCourseChunk> promoted = new ArrayList<>();
        Set<String> covered = new java.util.LinkedHashSet<>();
        int promotionLimit = Math.min(Math.max(1, maxPromoted), chunks.size());

        while (promoted.size() < promotionLimit && covered.size() < tokens.size()) {
            RetrievedCourseChunk best = null;
            int bestNewHits = 0;
            double bestScore = Double.NEGATIVE_INFINITY;
            for (RetrievedCourseChunk chunk : remaining) {
                Set<String> hits = hitTokens(chunk.content(), tokens);
                hits.removeAll(covered);
                int newHits = hits.size();
                double score = normalizedRetrievalScore(chunk.score());
                if (newHits > bestNewHits || (newHits == bestNewHits && newHits > 0 && score > bestScore)) {
                    best = chunk;
                    bestNewHits = newHits;
                    bestScore = score;
                }
            }
            if (best == null || bestNewHits <= 0) {
                break;
            }
            promoted.add(best);
            covered.addAll(hitTokens(best.content(), tokens));
            remaining.remove(best);
        }

        if (promoted.isEmpty()) {
            return chunks;
        }
        List<RetrievedCourseChunk> result = new ArrayList<>(promoted);
        for (RetrievedCourseChunk chunk : chunks) {
            if (!promoted.contains(chunk)) {
                result.add(chunk);
            }
        }
        return result;
    }

    public static boolean topChunksCoverQuestion(String question, List<RetrievedCourseChunk> chunks, int inspect) {
        if (chunks == null || chunks.isEmpty()) {
            return false;
        }
        List<String> tokens = distinctiveTokens(question);
        if (tokens.isEmpty()) {
            return true;
        }
        int limit = Math.min(Math.max(1, inspect), chunks.size());
        boolean definition = isDefinitionQuestion(question);
        boolean anyHit = false;
        boolean anyDefinition = false;
        for (int i = 0; i < limit; i++) {
            RetrievedCourseChunk chunk = chunks.get(i);
            if (hitCount(chunk.content(), tokens) > 0) {
                anyHit = true;
            }
            String normalized = TextSanitizer.normalizeAccentInsensitive(
                    chunk.content() == null ? "" : chunk.content()
            ).toLowerCase(Locale.ROOT);
            if (looksLikeDefinition(normalized, tokens)) {
                anyDefinition = true;
            }
        }
        return definition ? anyDefinition : anyHit;
    }

    /**
     * Conservative gate for optional sources such as Gold Q&A teaching notes.
     * A semantic score alone must not attach an unrelated teacher note to the answer.
     */
    public static boolean hasDistinctiveOverlap(String question, RetrievedCourseChunk chunk, int minimumHits) {
        if (chunk == null || chunk.content() == null || chunk.content().isBlank()) {
            return false;
        }
        List<String> tokens = distinctiveTokens(question);
        if (tokens.isEmpty()) {
            return false;
        }
        return hitCount(chunk.content(), tokens) >= Math.max(1, minimumHits);
    }

    static double alignmentScore(
            String question,
            RetrievedCourseChunk chunk,
            List<String> tokens,
            boolean definition
    ) {
        String content = chunk.content() == null ? "" : chunk.content();
        String normalized = TextSanitizer.normalizeAccentInsensitive(content).toLowerCase(Locale.ROOT);
        int hits = hitCount(content, tokens);
        String leadingContent = normalized.substring(0, Math.min(normalized.length(), 500));
        int leadingHits = hitCount(leadingContent, tokens);
        double score = hits * 3.0 + leadingHits * 2.0 + repeatedTermScore(normalized, tokens);
        score += functionCallHitCount(question, normalized) * 8.0;
        score += methodEvidenceAdjustment(question, content);
        if (definition && looksLikeDefinition(normalized, tokens)) {
            score += 4.0;
        }
        score += headingHitCount(chunk, tokens) * 6.0;
        score += normalizedRetrievalScore(chunk.score());
        if (isRecapHeading(chunk.sectionTitle()) || isRecapHeading(chunk.chapterTitle())) {
            score -= 12.0;
        }
        if (isLikelyNavigationChunk(chunk)) {
            score -= 20.0;
        }
        return score;
    }

    /**
     * A named method must be backed by an actual call such as {@code t.append(x)}.
     * A regex note or a quoted method catalog can contain the same word without
     * explaining the operation the student asked about.
     */
    private static double methodEvidenceAdjustment(String question, String content) {
        List<String> identifiers = codeIdentifiers(question);
        if (identifiers.isEmpty() || content == null || content.isBlank()) {
            return 0;
        }
        String lower = content.toLowerCase(Locale.ROOT);
        double adjustment = 0;
        boolean hasMethodCall = false;
        for (String identifier : identifiers) {
            boolean methodCall = lower.contains("." + identifier + "(") || lower.contains(identifier + "(");
            hasMethodCall = hasMethodCall || methodCall;
            if (methodCall) {
                adjustment += 16;
            } else if (lower.contains("'" + identifier + "'") || lower.contains("\"" + identifier + "\"")) {
                adjustment -= 8;
            }
        }
        boolean regexExplanation = lower.contains("asterisk")
                || lower.contains("plus sign")
                || lower.contains("regular expression");
        if (regexExplanation && !hasMethodCall) {
            adjustment -= 12;
        }
        int dunderCount = lower.split("__", -1).length - 1;
        if (dunderCount >= 8 && !hasMethodCall) {
            adjustment -= 10;
        }
        return adjustment;
    }

    private static List<String> codeIdentifiers(String question) {
        List<String> identifiers = new ArrayList<>();
        Matcher matcher = CODE_IDENTIFIER.matcher(question == null ? "" : question.toLowerCase(Locale.ROOT));
        while (matcher.find()) {
            String identifier = matcher.group(1);
            if (identifier.length() < 3
                    || STOP_WORDS.contains(identifier)
                    || GENERIC_TOKENS.contains(identifier)
                    || identifiers.contains(identifier)) {
                continue;
            }
            identifiers.add(identifier);
        }
        return identifiers;
    }

    private static int headingHitCount(RetrievedCourseChunk chunk, List<String> tokens) {
        String heading = (blankToEmpty(chunk.chapterTitle()) + " " + blankToEmpty(chunk.sectionTitle())).trim();
        if (heading.isBlank() || tokens == null || tokens.isEmpty()) {
            return 0;
        }
        return hitCount(heading, tokens);
    }

    /**
     * One passing mention scores the same as a chapter that keeps using the term.
     * Extra occurrences, capped, let a real JDBC section beat a front-matter aside.
     */
    private static double repeatedTermScore(String normalizedContent, List<String> tokens) {
        if (normalizedContent == null || normalizedContent.isBlank() || tokens == null || tokens.isEmpty()) {
            return 0;
        }
        double score = 0;
        for (String token : tokens) {
            if (token.length() < 4) {
                continue;
            }
            int extra = Math.max(0, occurrenceCount(normalizedContent, token) - 1);
            score += Math.min(4, extra) * 2.0;
        }
        return score;
    }

    private static int occurrenceCount(String normalizedContent, String token) {
        Matcher matcher = Pattern.compile(
                "(?<![\\p{L}\\p{N}])" + Pattern.quote(token) + "(?![\\p{L}\\p{N}])",
                Pattern.UNICODE_CHARACTER_CLASS
        ).matcher(normalizedContent);
        int count = 0;
        while (matcher.find() && count < 8) {
            count++;
        }
        return count;
    }

    private static boolean isFrontMatterHeading(String heading) {
        return heading != null
                && !heading.isBlank()
                && ChapterHeadingUtils.isBookFrontMatterTitle(heading);
    }

    static boolean isRecapHeading(String heading) {
        String normalized = TextSanitizer.normalizeAccentInsensitive(heading == null ? "" : heading)
                .toLowerCase(Locale.ROOT)
                .trim();
        return normalized.matches("summar(?:y|ies)|abstract|review questions|exercises|problems|key terms");
    }

    private static int functionCallHitCount(String question, String normalizedContent) {
        int hits = 0;
        Matcher matcher = FUNCTION_CALL.matcher(
                question == null ? "" : question.toLowerCase(Locale.ROOT)
        );
        while (matcher.find()) {
            if (normalizedContent.contains(matcher.group(1))) {
                hits++;
            }
        }
        return hits;
    }

    static boolean isDefinitionQuestion(String question) {
        String normalized = TextSanitizer.normalizeAccentInsensitive(question).toLowerCase(Locale.ROOT);
        return normalized.contains(" la gi")
                || normalized.endsWith(" la gi")
                || normalized.contains("la gi ")
                || normalized.contains("what is")
                || normalized.contains("dinh nghia")
                || normalized.contains("khai niem")
                || normalized.contains("khac nhau")
                || normalized.contains("difference")
                || normalized.contains("khac gi");
    }

    static List<String> distinctiveTokens(String question) {
        String normalized = TextSanitizer.normalizeAccentInsensitive(question).toLowerCase(Locale.ROOT);
        List<String> tokens = new ArrayList<>();
        Matcher functionCall = FUNCTION_CALL.matcher(
                question == null ? "" : question.toLowerCase(Locale.ROOT)
        );
        while (functionCall.find()) {
            String functionName = functionCall.group(1);
            if (!STOP_WORDS.contains(functionName)
                    && !GENERIC_TOKENS.contains(functionName)
                    && !tokens.contains(functionName)) {
                tokens.add(functionName);
            }
        }
        for (String raw : normalized.split("\\s+")) {
            String token = raw.trim().replaceAll("[^a-z0-9]+", "");
            if (token.length() < 3 || STOP_WORDS.contains(token) || GENERIC_TOKENS.contains(token)) {
                continue;
            }
            if (!tokens.contains(token)) {
                tokens.add(token);
            }
        }
        return tokens;
    }

    private static int hitCount(String content, List<String> tokens) {
        if (content == null || tokens == null || tokens.isEmpty()) {
            return 0;
        }
        String normalized = TextSanitizer.normalizeAccentInsensitive(content).toLowerCase(Locale.ROOT);
        int hits = 0;
        for (String token : tokens) {
            Pattern wholeTerm = Pattern.compile(
                    "(?<![\\p{L}\\p{N}])" + Pattern.quote(token) + "(?![\\p{L}\\p{N}])",
                    Pattern.UNICODE_CHARACTER_CLASS
            );
            if (wholeTerm.matcher(normalized).find()) {
                hits++;
            }
        }
        return hits;
    }

    private static Set<String> hitTokens(String content, List<String> tokens) {
        Set<String> hits = new java.util.LinkedHashSet<>();
        if (content == null || tokens == null || tokens.isEmpty()) {
            return hits;
        }
        String normalized = TextSanitizer.normalizeAccentInsensitive(content).toLowerCase(Locale.ROOT);
        for (String token : tokens) {
            Pattern wholeTerm = Pattern.compile(
                    "(?<![\\p{L}\\p{N}])" + Pattern.quote(token) + "(?![\\p{L}\\p{N}])",
                    Pattern.UNICODE_CHARACTER_CLASS
            );
            if (wholeTerm.matcher(normalized).find()) {
                hits.add(token);
            }
        }
        return hits;
    }

    private static boolean looksLikeDefinition(String normalizedContent, List<String> tokens) {
        String leading = normalizedContent.substring(0, Math.min(normalizedContent.length(), 500));
        for (String token : tokens) {
            if (token.length() < 3) {
                continue;
            }
            int tokenIndex = leading.indexOf(token);
            if (tokenIndex < 0) {
                continue;
            }
            String following = leading.substring(
                    tokenIndex,
                    Math.min(leading.length(), tokenIndex + 160)
            );
            boolean conceptStartsPassage = tokenIndex <= 32
                    && following.matches("(?s).*\\b(is|are|refers to|means|defines|defined as|known as|stands for)\\b.*");
            boolean explicitDefinition = following.matches(
                    "(?s).*(\\b(is a|is an|refers to|means|defines|defined as|known as|stands for|la mot|duoc goi la)\\b"
                            + "|\\bare\\s+(?:a\\s+|an\\s+)?[a-z0-9]).*"
            );
            if (conceptStartsPassage || explicitDefinition) {
                return true;
            }
        }
        return false;
    }

    private static String dedupeKey(RetrievedCourseChunk chunk) {
        String material = chunk.materialId() == null ? "" : chunk.materialId();
        String content = chunk.content().replaceAll("\\s+", " ").trim();
        String prefix = content.length() <= 96 ? content : content.substring(0, 96);
        return material + "|" + prefix;
    }

    private static double normalizedRetrievalScore(Double score) {
        if (score == null || score.isNaN()) {
            return 0.0;
        }
        if (score <= 1.0) {
            return Math.max(0.0, score);
        }
        return Math.min(3.0, Math.log1p(score));
    }

    private static String blankToEmpty(String value) {
        return value == null ? "" : value;
    }
}
