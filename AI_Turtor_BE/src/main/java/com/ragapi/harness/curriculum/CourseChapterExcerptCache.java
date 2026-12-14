package com.ragapi.harness.curriculum;

import com.ragapi.harness.entity.CourseChapterOutline;
import com.ragapi.harness.model.RetrievedCourseChunk;
import com.ragapi.harness.util.ChapterKeyUtils;
import com.ragapi.harness.repository.CourseChapterOutlineRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chapter excerpts for one course, shared by every student who opens that chat.
 * The text is the stored mentor excerpt. This cache never reads the book file.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CourseChapterExcerptCache {

    public static final int EXCERPT_LIMIT = 12_000;

    private final CourseChapterOutlineRepository outlineRepository;
    private final ConcurrentHashMap<String, Map<String, ChapterExcerpt>> courses = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Set<String>> ambiguousTitles = new ConcurrentHashMap<>();

    public void loadCourse(String courseId) {
        String key = normalize(courseId);
        if (key == null || courses.containsKey(key)) {
            return;
        }
        courses.putIfAbsent(key, readStored(key));
    }

    /** Replaces one course with chapter text already stored in the search index. */
    public void replaceFromChunks(String courseId, List<RetrievedCourseChunk> chunks) {
        String key = normalize(courseId);
        if (key == null) {
            return;
        }
        Map<String, ChunkAccumulator> grouped = new LinkedHashMap<>();
        Set<String> ambiguous = new LinkedHashSet<>();
        if (chunks != null) {
            for (RetrievedCourseChunk chunk : chunks) {
                if (chunk == null || chunk.content() == null || chunk.content().isBlank()) {
                    continue;
                }
                if (chunk.courseId() == null || !key.equalsIgnoreCase(chunk.courseId().trim())) {
                    continue;
                }
                // The indexer suffixes translated representations with -vi. A source
                // document written in Vietnamese must remain eligible for preview.
                if ((chunk.chunkId() != null && chunk.chunkId().endsWith("-vi"))
                        || "SECTION".equalsIgnoreCase(chunk.nodeType())) {
                    continue;
                }
                String title = chunk.chapterTitle() == null || chunk.chapterTitle().isBlank()
                        ? chunk.chapterId()
                        : chunk.chapterTitle();
                if (title != null && !title.isBlank()) {
                    addIndexedExcerpt(grouped, ambiguous, title, chunk,
                            chunk.materialId() + "|" + chunk.chapterId(), null);
                }
                String sectionTitle = chunk.sectionTitle();
                if (sectionTitle != null && !sectionTitle.isBlank()
                        && !ChapterKeyUtils.toChapterKey(sectionTitle).equals(
                        ChapterKeyUtils.toChapterKey(title))) {
                    addIndexedExcerpt(grouped, ambiguous, sectionTitle, chunk,
                            chunk.materialId() + "|" + chunk.chapterId() + "|" + chunk.sectionId(),
                            ChapterKeyUtils.toChapterKey(title));
                }
            }
        }
        Map<String, ChapterExcerpt> loaded = new LinkedHashMap<>();
        for (Map.Entry<String, ChunkAccumulator> entry : grouped.entrySet()) {
            if (ambiguous.contains(entry.getKey())) {
                continue;
            }
            ChunkAccumulator group = entry.getValue();
            String body = group.text.toString().trim();
            if (body.isBlank()) {
                continue;
            }
            loaded.put(entry.getKey(), new ChapterExcerpt(
                    entry.getKey(),
                    group.title,
                    body,
                    group.materialId,
                    group.totalChars,
                    group.parentChapterKey,
                    group.sourceChapterId,
                    group.sourceChapterTitle,
                    group.sourceSectionId
            ));
        }
        ambiguousTitles.put(key, Set.copyOf(ambiguous));
        courses.put(key, Map.copyOf(loaded));
        if (!ambiguous.isEmpty()) {
            log.warn("Withheld {} ambiguous indexed headings for courseId={}; outline keys need source identity",
                    ambiguous.size(), key);
        }
        log.info("Loaded {} indexed chapter chunk groups into memory (courseId={})", loaded.size(), key);
    }

    private static void addIndexedExcerpt(Map<String, ChunkAccumulator> grouped, Set<String> ambiguous,
                                          String title,
                                          RetrievedCourseChunk chunk, String sourceIdentity,
                                          String parentChapterKey) {
        String key = ChapterKeyUtils.toChapterKey(title);
        ChunkAccumulator group = grouped.computeIfAbsent(key, ignored ->
                new ChunkAccumulator(title.trim(), chunk.materialId(), sourceIdentity,
                        parentChapterKey, chunk.chapterId(), chunk.chapterTitle(),
                        parentChapterKey == null ? null : chunk.sectionId()));
        // A title-only outline key cannot identify either source after a collision.
        // Withhold both until the caller supplies a source-qualified identity.
        if (!group.sourceIdentity.equals(sourceIdentity)) {
            ambiguous.add(key);
            return;
        }
        String piece = chunk.content().trim();
        group.totalChars += piece.length();
        if (group.text.length() >= EXCERPT_LIMIT) {
            return;
        }
        if (!group.text.isEmpty()) {
            group.text.append("\n\n");
        }
        int room = EXCERPT_LIMIT - group.text.length();
        group.text.append(piece, 0, Math.min(piece.length(), room));
    }

    private static final class ChunkAccumulator {
        private final String title;
        private final String materialId;
        private final String sourceIdentity;
        private final String parentChapterKey;
        private final String sourceChapterId;
        private final String sourceChapterTitle;
        private final String sourceSectionId;
        private final StringBuilder text = new StringBuilder();
        private long totalChars;

        private ChunkAccumulator(String title, String materialId, String sourceIdentity,
                                 String parentChapterKey, String sourceChapterId,
                                 String sourceChapterTitle, String sourceSectionId) {
            this.title = title;
            this.materialId = materialId;
            this.sourceIdentity = sourceIdentity;
            this.parentChapterKey = parentChapterKey;
            this.sourceChapterId = sourceChapterId;
            this.sourceChapterTitle = sourceChapterTitle;
            this.sourceSectionId = sourceSectionId;
        }
    }

    public boolean isLoaded(String courseId) {
        String key = normalize(courseId);
        return key != null && courses.containsKey(key);
    }

    public boolean hasAmbiguousTitle(String courseId, String chapterKey) {
        String key = normalize(courseId);
        return key != null && chapterKey != null
                && ambiguousTitles.getOrDefault(key, Set.of()).contains(chapterKey.trim());
    }

    public List<ChapterExcerpt> chapters(String courseId) {
        String key = normalize(courseId);
        if (key == null) {
            return List.of();
        }
        Map<String, ChapterExcerpt> loaded = courses.get(key);
        return loaded == null ? List.of() : loaded.values().stream()
                .filter(excerpt -> excerpt.parentChapterKey() == null)
                .toList();
    }

    /** Indexed section titles under one source chapter, in natural title order. */
    public List<String> sectionsUnder(String courseId, String materialId, String chapterTitle) {
        String key = normalize(courseId);
        Map<String, ChapterExcerpt> loaded = key == null ? null : courses.get(key);
        if (loaded == null || materialId == null || chapterTitle == null) {
            return List.of();
        }
        String parentKey = ChapterKeyUtils.toChapterKey(chapterTitle);
        return loaded.values().stream()
                .filter(section -> materialId.equals(section.materialId())
                        && parentKey.equals(section.parentChapterKey()))
                .map(ChapterExcerpt::title)
                .distinct()
                .sorted(ChapterOutlineService::compareNaturalTitle)
                .toList();
    }

    public Optional<String> excerpt(String courseId, String chapterKey) {
        ChapterExcerpt stored = stored(courseId, chapterKey);
        if (stored == null || stored.text() == null || stored.text().isBlank()) {
            return Optional.empty();
        }
        return Optional.of(stored.text());
    }

    public Optional<ChapterExcerpt> find(String courseId, String chapterKey) {
        ChapterExcerpt stored = stored(courseId, chapterKey);
        return stored == null ? Optional.empty() : Optional.of(stored);
    }

    public Optional<ChapterExcerpt> match(String courseId, String question) {
        String key = normalize(courseId);
        if (key == null || question == null || question.isBlank()) {
            return Optional.empty();
        }
        Map<String, ChapterExcerpt> loaded = courses.get(key);
        if (loaded == null || loaded.isEmpty()) {
            return Optional.empty();
        }
        String foldedQuestion = fold(question);
        Set<String> questionWords = words(foldedQuestion);
        ChapterExcerpt best = null;
        int bestScore = 0;
        for (ChapterExcerpt candidate : loaded.values()) {
            int score = score(candidate, foldedQuestion, questionWords);
            if (score > bestScore) {
                best = candidate;
                bestScore = score;
            }
        }
        return bestScore > 0 ? Optional.of(best) : Optional.empty();
    }

    public void evictCourse(String courseId) {
        String key = normalize(courseId);
        if (key != null) {
            courses.remove(key);
            ambiguousTitles.remove(key);
        }
    }

    private ChapterExcerpt stored(String courseId, String chapterKey) {
        String key = normalize(courseId);
        String chapter = chapterKey == null ? null : chapterKey.trim();
        if (key == null || chapter == null || chapter.isEmpty()) {
            return null;
        }
        Map<String, ChapterExcerpt> loaded = courses.get(key);
        return loaded == null ? null : loaded.get(chapter);
    }

    private Map<String, ChapterExcerpt> readStored(String courseId) {
        List<CourseChapterOutline> outlines = outlineRepository.findByCourseIdOrderByTitleAsc(courseId);
        if (outlines == null || outlines.isEmpty()) {
            return Map.of();
        }
        Map<String, ChapterExcerpt> loaded = new LinkedHashMap<>();
        Set<String> ambiguous = new LinkedHashSet<>();
        for (CourseChapterOutline outline : outlines) {
            if (outline == null || outline.getChapterKey() == null || outline.getChapterKey().isBlank()) {
                continue;
            }
            String text = cap(outline.getMentorExcerpt());
            if (text == null) {
                continue;
            }
            String chapterKey = outline.getChapterKey().trim();
            if (loaded.containsKey(chapterKey)) {
                ambiguous.add(chapterKey);
                continue;
            }
            loaded.put(chapterKey, new ChapterExcerpt(
                    chapterKey,
                    outline.getTitle() == null ? "" : outline.getTitle().trim(),
                    text,
                    firstMaterialId(outline),
                    outline.getApproxChars() == null || outline.getApproxChars() <= 0
                            ? text.length() : outline.getApproxChars(),
                    null, null, null, null
            ));
        }
        ambiguous.forEach(loaded::remove);
        ambiguousTitles.put(courseId, Set.copyOf(ambiguous));
        log.info("Loaded {} stored chapter excerpts into memory (courseId={})", loaded.size(), courseId);
        return Map.copyOf(loaded);
    }

    private static int score(ChapterExcerpt candidate, String foldedQuestion, Set<String> questionWords) {
        String title = fold(candidate.title());
        if (title.length() >= 4 && foldedQuestion.contains(title)) {
            return 1_000 + title.length();
        }
        // One shared word is not a chapter: "Interface trong Java" is not "The Java Language
        // Specification", and "Servlet là gì" is not only "Writing Your First Servlet".
        // At least half of the title's own words must be in the question.
        Set<String> titleWords = new java.util.LinkedHashSet<>(words(title));
        titleWords.removeAll(UNIT_WORDS);
        int overlap = 0;
        for (String word : titleWords) {
            if (questionWords.contains(word)) {
                overlap++;
            }
        }
        return overlap > 0 && overlap * 2 >= titleWords.size() ? overlap : 0;
    }

    /** The chapter whose whole title the question names ("Bài 3: Algorithm Analysis"). */
    public Optional<ChapterExcerpt> matchWholeTitle(String courseId, String question) {
        return match(courseId, question)
                .filter(chapter -> {
                    String title = fold(chapter.title());
                    return title.length() >= 4 && fold(question).contains(title);
                });
    }

    private static final Set<String> UNIT_WORDS = Set.of(
            "chapter", "part", "unit", "lesson", "module", "chuong", "phan", "the");

    private static Set<String> words(String folded) {
        if (folded == null || folded.isBlank()) {
            return Set.of();
        }
        Set<String> words = new java.util.LinkedHashSet<>();
        for (String word : folded.split("[^\\p{L}\\p{N}]+")) {
            if (word.length() >= 4) {
                words.add(word);
            }
        }
        return words;
    }

    private static String firstMaterialId(CourseChapterOutline outline) {
        if (outline.getSourceMaterialIds() == null) {
            return "";
        }
        for (String materialId : outline.getSourceMaterialIds()) {
            if (materialId != null && !materialId.isBlank()) {
                return materialId.trim();
            }
        }
        return "";
    }

    static String cap(String excerpt) {
        if (excerpt == null || excerpt.isBlank()) {
            return null;
        }
        String trimmed = excerpt.trim();
        return trimmed.length() > EXCERPT_LIMIT ? trimmed.substring(0, EXCERPT_LIMIT).trim() : trimmed;
    }

    private static String normalize(String courseId) {
        if (courseId == null || courseId.isBlank()) {
            return null;
        }
        return courseId.trim();
    }

    private static String fold(String value) {
        if (value == null) {
            return "";
        }
        return Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT);
    }

    public record ChapterExcerpt(String chapterKey, String title, String text,
                                 String materialId, long totalChars, String parentChapterKey,
                                 String sourceChapterId, String sourceChapterTitle,
                                 String sourceSectionId) {
    }
}
