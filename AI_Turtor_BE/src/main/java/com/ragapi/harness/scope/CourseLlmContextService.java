package com.ragapi.harness.scope;

import com.ragapi.entity.Course;
import com.ragapi.entity.CourseLlmContext;
import com.ragapi.dto.cotraining.ChapterOutlineView;
import com.ragapi.harness.curriculum.ChapterOutlineService;
import com.ragapi.repository.CourseLlmContextRepository;
import com.ragapi.repository.CourseRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The course context the scope gate gives the LLM. Admins write it as
 * Markdown; until they do, a draft is built from the syllabus and chapter
 * titles so every course still has a scope.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CourseLlmContextService {

    public static final int MAX_MARKDOWN_LENGTH = 12_000;
    private static final int DRAFT_SYLLABUS_CHARS = 1_500;
    private static final int MATERIAL_MAP_CHARS = 1_500;
    private static final Pattern SUB_SECTION = Pattern.compile("^\\s*\\d+\\.\\d+");
    /** "10.3 Title", "10 CASE STUDY", "Chapter 3: Title", "Chương 2 - ..." → the chapter number. */
    private static final Pattern CHAPTER_NUMBER = Pattern.compile(
            "^\\s*(?:(?:chapter|chương|chuong)\\s*:?\\s*)?(\\d+)(?![\\d])", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private final CourseLlmContextRepository repository;
    private final CourseRepository courseRepository;
    private final ChapterOutlineService chapterOutlineService;

    /** What the admin page shows: the saved Markdown, or a draft to start from. */
    public record ContextView(String courseId, String courseName, String markdown, boolean saved,
                              String updatedBy, LocalDateTime updatedAt) {}

    public ContextView view(String courseId) {
        String safeCourseId = requireCourseId(courseId);
        Optional<Course> course = courseRepository.findByCourseId(safeCourseId);
        String courseName = course.map(Course::getCourseName).orElse(null);
        return repository.findByCourseId(safeCourseId)
                .filter(saved -> hasText(saved.getMarkdown()))
                .map(saved -> new ContextView(safeCourseId, courseName, saved.getMarkdown(), true,
                        saved.getUpdatedBy(), saved.getUpdatedAt()))
                .orElseGet(() -> new ContextView(safeCourseId, courseName, draft(safeCourseId, course.orElse(null)),
                        false, null, null));
    }

    /** The context text for prompts: saved Markdown first, otherwise the generated draft. */
    public String promptContext(String courseId) {
        try {
            return view(courseId).markdown();
        } catch (RuntimeException error) {
            log.warn("Course LLM context unavailable for {}: {}", courseId, error.getMessage());
            return "";
        }
    }

    /** Version tag of the context, so cached scope decisions end when the admin edits it. */
    public String version(String courseId) {
        return repository.findByCourseId(courseId)
                .map(saved -> String.valueOf(saved.getUpdatedAt()))
                .orElse("draft");
    }

    public ContextView save(String courseId, String markdown, String actor) {
        String safeCourseId = requireCourseId(courseId);
        String text = markdown == null ? "" : markdown.strip();
        if (text.isEmpty()) {
            throw new IllegalArgumentException("Ngữ cảnh môn học không được để trống");
        }
        if (text.length() > MAX_MARKDOWN_LENGTH) {
            throw new IllegalArgumentException("Ngữ cảnh môn học tối đa " + MAX_MARKDOWN_LENGTH + " ký tự");
        }
        if (courseRepository.findByCourseId(safeCourseId).isEmpty()) {
            throw new IllegalArgumentException("Không tìm thấy môn " + safeCourseId);
        }
        LocalDateTime now = LocalDateTime.now();
        CourseLlmContext context = repository.findByCourseId(safeCourseId)
                .orElseGet(() -> CourseLlmContext.builder()
                        .id(UUID.randomUUID().toString())
                        .courseId(safeCourseId)
                        .createdAt(now)
                        .build());
        context.setMarkdown(text);
        context.setUpdatedBy(actor);
        context.setUpdatedAt(now);
        repository.save(context);
        return view(safeCourseId);
    }

    /** Back to the generated draft. */
    public ContextView reset(String courseId) {
        String safeCourseId = requireCourseId(courseId);
        repository.findByCourseId(safeCourseId).ifPresent(repository::delete);
        return view(safeCourseId);
    }

    String draft(String courseId, Course course) {
        StringBuilder text = new StringBuilder();
        String name = course == null || !hasText(course.getCourseName()) ? courseId : course.getCourseName().trim();
        text.append("# Ngữ cảnh môn ").append(courseId).append(" — ").append(name).append("\n\n");
        text.append("## Môn học này dạy gì\n");
        String syllabus = course == null ? "" : firstText(course.getSyllabusVietnamese(), course.getDescription());
        text.append(hasText(syllabus)
                ? cut(syllabus.strip(), DRAFT_SYLLABUS_CHARS)
                : "- (Admin mô tả ngắn phạm vi môn học tại đây)").append("\n\n");
        String chapters = materialMap(courseId);
        if (!chapters.isEmpty()) {
            text.append("## Chủ đề trong tài liệu\n").append(chapters).append("\n\n");
        }
        text.append("""
                ## Cách hiểu từ ngữ trong môn
                - (Mẫu: <cách sinh viên hay gọi> = <thuật ngữ trong môn>)
                - (Ghi các biệt danh, từ lóng, tên viết tắt sinh viên hay dùng và nghĩa của chúng trong môn)

                ## Ngoài phạm vi
                - (Chỉ ghi chủ đề cụ thể môn này KHÔNG dạy, ví dụ: "lập trình shell script nâng cao")
                """);
        return text.toString();
    }

    /**
     * The course as the uploaded materials define it: the main chapter titles, generated on
     * every call, so the scope check knows every topic without the admin listing them.
     */
    public String materialMap(String courseId) {
        return coveringMap(mainChapterTitles(courseId), MATERIAL_MAP_CHARS);
    }

    /**
     * Fits the titles into the budget while covering the WHOLE book: titles are grouped by
     * their chapter number ("10.3 ..." belongs to chapter 10) and taken one per chapter in
     * turn, so a short budget never stops at the first chapters. Kept in book order.
     */
    static String coveringMap(List<String> titles, int budget) {
        if (titles == null || titles.isEmpty()) return "";
        java.util.LinkedHashMap<String, List<Integer>> chapters = new java.util.LinkedHashMap<>();
        for (int index = 0; index < titles.size(); index++) {
            Matcher number = CHAPTER_NUMBER.matcher(titles.get(index));
            String chapter = number.lookingAt() ? number.group(1) : "#" + index;
            chapters.computeIfAbsent(chapter, key -> new java.util.ArrayList<>()).add(index);
        }
        java.util.TreeSet<Integer> chosen = new java.util.TreeSet<>();
        int used = 0;
        for (int round = 0; ; round++) {
            boolean added = false;
            for (List<Integer> rows : chapters.values()) {
                if (round >= rows.size()) continue;
                int row = rows.get(round);
                int cost = titles.get(row).length() + 3;
                if (used + cost > budget) continue;
                chosen.add(row);
                used += cost;
                added = true;
            }
            if (!added) break;
        }
        StringBuilder map = new StringBuilder();
        for (int row : chosen) map.append("- ").append(titles.get(row)).append('\n');
        return map.toString().strip();
    }

    /**
     * Top-level chapters only. A long textbook lists dozens of sub-sections of chapter 1 first;
     * taking the first N outline rows would describe the course as chapter 1.
     */
    List<String> mainChapterTitles(String courseId) {
        List<ChapterOutlineView> outline;
        try {
            outline = chapterOutlineService.suggestChapters(courseId);
        } catch (RuntimeException error) {
            log.debug("Chapter titles unavailable for {}: {}", courseId, error.getMessage());
            return List.of();
        }
        if (outline == null || outline.isEmpty()) return List.of();
        int topLevel = outline.stream().mapToInt(ChapterOutlineView::getTocLevel)
                .filter(level -> level > 0).min().orElse(0);
        return outline.stream()
                .filter(view -> topLevel == 0 || view.getTocLevel() == topLevel)
                .map(ChapterOutlineView::getTitle)
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(title -> !title.isBlank())
                // Without levels, numbered sub-sections ("1.2", "1.2.3") are not main chapters.
                .filter(title -> topLevel > 0 || !SUB_SECTION.matcher(title).lookingAt())
                .distinct()
                .toList();
    }

    private static String requireCourseId(String courseId) {
        if (!hasText(courseId)) throw new IllegalArgumentException("courseId is required");
        return courseId.trim();
    }

    private static String firstText(String... values) {
        for (String value : values) {
            if (hasText(value)) return value;
        }
        return "";
    }

    private static String cut(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max).stripTrailing() + "…";
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
