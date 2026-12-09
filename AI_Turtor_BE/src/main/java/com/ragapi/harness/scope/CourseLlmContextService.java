package com.ragapi.harness.scope;

import com.ragapi.entity.Course;
import com.ragapi.entity.CourseLlmContext;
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
    private static final int DRAFT_CHAPTERS = 15;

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
        List<String> chapters = chapterTitles(courseId);
        if (!chapters.isEmpty()) {
            text.append("## Chủ đề trong tài liệu\n");
            chapters.forEach(title -> text.append("- ").append(title).append('\n'));
            text.append('\n');
        }
        text.append("""
                ## Cách hiểu từ ngữ trong môn
                - (Ví dụ cho môn Hệ điều hành: "chim cánh cụt" = Tux, linh vật của Linux → hiểu là hỏi về Linux)
                - (Ghi các biệt danh, từ lóng, tên viết tắt sinh viên hay dùng và nghĩa của chúng trong môn)

                ## Ngoài phạm vi
                - Câu hỏi không liên quan tới nội dung môn học (đời sống, giải trí, môn học khác...).
                """);
        return text.toString();
    }

    private List<String> chapterTitles(String courseId) {
        try {
            return chapterOutlineService.suggestChapters(courseId).stream()
                    .map(view -> view.getTitle())
                    .filter(Objects::nonNull)
                    .map(String::trim)
                    .filter(title -> !title.isBlank())
                    .distinct()
                    .limit(DRAFT_CHAPTERS)
                    .toList();
        } catch (RuntimeException error) {
            log.debug("Chapter titles unavailable for {}: {}", courseId, error.getMessage());
            return List.of();
        }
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
