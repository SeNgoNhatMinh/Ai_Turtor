package com.ragapi.harness.curriculum;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ragapi.harness.entity.CourseChapterOutline;
import com.ragapi.harness.repository.CourseChapterOutlineRepository;
import com.ragapi.harness.util.StudyLessonTitles;
import com.ragapi.service.llm.OpenRouterChatService;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Gives every course's study chapters a short Vietnamese lesson name, the way
 * the PRJ301 chips read ("Bài 4: Dùng JSP để hiển thị nội dung"), without a
 * per-course hand-written map. The names are written once by the utility LLM
 * for the whole chapter list and stored on the outline, so reading a welcome
 * never calls a model again. When no name exists (model offline, slow, or the
 * answer did not parse) the rule-based label from {@link StudyLessonTitles} is
 * shown instead, so the welcome never waits on or breaks because of the LLM.
 */
@Slf4j
@Service
public class ChapterTitleLocalizer {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int MAX_TITLES_PER_PROMPT = 40;
    private static final long RETRY_AFTER_FAILURE_MS = 15 * 60 * 1000L;
    /** 1 = Vietnamese only, 2 = Vietnamese name plus the English keyword. */
    static final int STYLE = 2;

    private final CourseChapterOutlineRepository outlineRepository;
    private final OpenRouterChatService chatService;
    private final long waitMillis;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "chapter-title-localizer");
        thread.setDaemon(true);
        return thread;
    });
    private final Map<String, CompletableFuture<Void>> inFlight = new ConcurrentHashMap<>();
    private final Map<String, Long> failedAt = new ConcurrentHashMap<>();

    public ChapterTitleLocalizer(
            CourseChapterOutlineRepository outlineRepository,
            OpenRouterChatService chatService,
            @Value("${app.chapter-title-localizer.wait-ms:12000}") long waitMillis
    ) {
        this.outlineRepository = outlineRepository;
        this.chatService = chatService;
        this.waitMillis = Math.max(0, waitMillis);
    }

    /**
     * Vietnamese names for these outline titles, keyed by title. Titles without
     * a stored name are named now; the call waits a short while for that and
     * otherwise returns what is already stored (the rest arrives on a later read).
     */
    public Map<String, String> namesFor(String courseId, List<String> titles) {
        if (courseId == null || courseId.isBlank() || titles == null || titles.isEmpty()) {
            return Map.of();
        }
        String safeCourseId = courseId.trim();
        Map<String, String> names = storedNames(safeCourseId);
        List<String> missing = titles.stream()
                .filter(title -> title != null && !title.isBlank())
                .filter(title -> !names.containsKey(key(title)))
                .distinct()
                .toList();
        if (missing.isEmpty() || !mayTry(safeCourseId)) {
            return names;
        }
        CompletableFuture<Void> job = inFlight.get(safeCourseId);
        if (job == null) {
            CompletableFuture<Void> candidate = new CompletableFuture<>();
            CompletableFuture<Void> existing = inFlight.putIfAbsent(safeCourseId, candidate);
            if (existing == null) {
                job = candidate;
                try {
                    executor.execute(() -> {
                        try {
                            nameAndStore(safeCourseId, missing);
                            candidate.complete(null);
                        } catch (Throwable error) {
                            candidate.completeExceptionally(error);
                        } finally {
                            inFlight.remove(safeCourseId, candidate);
                        }
                    });
                } catch (RuntimeException error) {
                    inFlight.remove(safeCourseId, candidate);
                    candidate.completeExceptionally(error);
                }
            } else {
                job = existing;
            }
        }
        try {
            job.get(waitMillis, TimeUnit.MILLISECONDS);
            return storedNames(safeCourseId);
        } catch (TimeoutException slow) {
            log.info("Vietnamese lesson names for {} are still being written; showing rule-based labels for now",
                    safeCourseId);
            return names;
        } catch (Exception error) {
            log.warn("Could not name lessons for {}: {}", safeCourseId, error.getMessage());
            return names;
        }
    }

    /** Read already approved/stored display names without waiting for an LLM translation job. */
    public Map<String, String> storedNamesFor(String courseId) {
        return courseId == null || courseId.isBlank() ? Map.of() : storedNames(courseId.trim());
    }

    private Map<String, String> storedNames(String courseId) {
        Map<String, String> names = new HashMap<>();
        for (CourseChapterOutline outline : outlineRepository.findByCourseIdOrderByTitleAsc(courseId)) {
            if (outline.getTitle() == null || outline.getStudentTitle() == null || outline.getStudentTitle().isBlank()) {
                continue;
            }
            if (!outline.getTitle().equals(outline.getStudentTitleSource())
                    || !Integer.valueOf(STYLE).equals(outline.getStudentTitleStyle())) {
                continue;
            }
            names.put(key(outline.getTitle()), outline.getStudentTitle());
        }
        return names;
    }

    private boolean mayTry(String courseId) {
        Long failed = failedAt.get(courseId);
        return failed == null || System.currentTimeMillis() - failed >= RETRY_AFTER_FAILURE_MS;
    }

    void nameAndStore(String courseId, List<String> titles) {
        Map<String, String> written = new HashMap<>();
        for (int start = 0; start < titles.size(); start += MAX_TITLES_PER_PROMPT) {
            List<String> batch = titles.subList(start, Math.min(titles.size(), start + MAX_TITLES_PER_PROMPT));
            String answer = chatService == null ? null : chatService.generateUtility(prompt(batch));
            written.putAll(parse(answer, batch));
        }
        if (written.isEmpty()) {
            failedAt.put(courseId, System.currentTimeMillis());
            log.warn("Lesson naming for {} returned nothing usable; retrying after {} min",
                    courseId, RETRY_AFTER_FAILURE_MS / 60000);
            return;
        }
        failedAt.remove(courseId);
        LocalDateTime now = LocalDateTime.now();
        int saved = 0;
        for (CourseChapterOutline outline : outlineRepository.findByCourseIdOrderByTitleAsc(courseId)) {
            String name = outline.getTitle() == null ? null : written.get(key(outline.getTitle()));
            if (name == null) {
                continue;
            }
            outline.setStudentTitle(name);
            outline.setStudentTitleSource(outline.getTitle());
            outline.setStudentTitleStyle(STYLE);
            outline.setUpdatedAt(now);
            outlineRepository.save(outline);
            saved++;
        }
        log.info("Stored lesson names for {}: {} of {} chapters, e.g. {}", courseId, saved, titles.size(),
                written.values().stream().limit(5).toList());
    }

    static String prompt(List<String> titles) {
        StringBuilder list = new StringBuilder();
        for (int i = 0; i < titles.size(); i++) {
            list.append(i + 1).append(". ").append(StudyLessonTitles.lessonSubject(titles.get(i))).append('\n');
        }
        return """
                Bạn đặt tên bài học cho sinh viên đại học ngành CNTT tại Việt Nam.
                Dưới đây là tên các chương trong giáo trình tiếng Anh của một môn học.
                Với mỗi chương, trả về 2 phần:
                - "vi": tên bài tiếng Việt ngắn gọn, tự nhiên như giảng viên Việt Nam nói (3–8 từ).
                  Giữ nguyên thuật ngữ quen dùng bằng tiếng Anh (Servlet, JSP, session, pointer, array, loop,
                  function, class, list, dictionary, file, SQL...). Không dịch máy từng chữ, không dài dòng.
                - "en": từ khóa tiếng Anh cốt lõi của chương (1–4 từ, Title Case), lấy từ chính tên chương gốc,
                  để sinh viên đối chiếu với giáo trình. Ví dụ: "Loops", "Variables & Expressions", "Recursion".

                Ví dụ:
                "Using JSPs to Display Content" -> {"vi": "Dùng JSP để hiển thị nội dung", "en": "JSP"}
                "Variables, expressions and statements" -> {"vi": "Biến, biểu thức và câu lệnh", "en": "Variables & Expressions"}
                "Iteration" -> {"vi": "Vòng lặp", "en": "Iteration"}
                "Regular expressions" -> {"vi": "Biểu thức chính quy", "en": "Regex"}

                Quy tắc:
                - Không thêm "Bài", "Chương" hay số thứ tự.
                - Không thêm nội dung không có trong tên chương.
                - Chỉ trả về JSON, không giải thích, đúng dạng:
                  [{"i": 1, "vi": "...", "en": "..."}, {"i": 2, "vi": "...", "en": "..."}]

                Danh sách chương:
                """ + list;
    }

    /** "Vòng lặp" + "Iteration" -> "Vòng lặp (Iteration)"; the keyword is dropped when the name already shows it. */
    static String combine(String vietnamese, String keyword) {
        String vi = clean(vietnamese);
        String en = clean(keyword);
        if (vi.isBlank()) {
            return "";
        }
        if (en.isBlank() || en.length() > 40 || vi.toLowerCase(Locale.ROOT).contains(en.toLowerCase(Locale.ROOT))) {
            return vi;
        }
        String combined = vi + " (" + en + ")";
        return combined.length() > 90 ? vi : combined;
    }

    /** Maps the model answer back to the original titles; anything malformed is skipped. */
    static Map<String, String> parse(String answer, List<String> titles) {
        Map<String, String> names = new HashMap<>();
        if (answer == null || answer.isBlank()) {
            return names;
        }
        int open = answer.indexOf('[');
        int close = answer.lastIndexOf(']');
        if (open < 0 || close <= open) {
            return names;
        }
        try {
            JsonNode array = JSON.readTree(answer.substring(open, close + 1));
            if (!array.isArray()) {
                return names;
            }
            Set<Integer> seen = ConcurrentHashMap.newKeySet();
            for (JsonNode item : array) {
                int index = item.path("i").asInt(-1) - 1;
                String name = combine(item.path("vi").asText(""), item.path("en").asText(""));
                if (index < 0 || index >= titles.size() || name.isBlank() || !seen.add(index)) {
                    continue;
                }
                names.put(key(titles.get(index)), name);
            }
        } catch (Exception error) {
            log.debug("Lesson naming answer did not parse: {}", error.getMessage());
        }
        return names;
    }

    private static String clean(String value) {
        String cleaned = value == null ? "" : value
                .replaceAll("[\\r\\n]+", " ")
                .replaceFirst("(?i)^\\s*(?:bài|bai|chương|chuong|lesson|chapter)\\s*\\d+\\s*[:.\\-–—]?\\s*", "")
                .replaceAll("^[\"'“”\\s]+|[\"'“”.\\s]+$", "")
                .replaceAll("\\s{2,}", " ")
                .trim();
        if (cleaned.length() < 2 || cleaned.length() > 90 || cleaned.codePoints().noneMatch(Character::isLetter)) {
            return "";
        }
        return cleaned;
    }

    static String key(String title) {
        return title == null ? "" : title.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }
}
