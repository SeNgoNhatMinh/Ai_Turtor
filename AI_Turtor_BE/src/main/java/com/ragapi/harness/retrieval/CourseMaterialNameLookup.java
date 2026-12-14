package com.ragapi.harness.retrieval;

import com.ragapi.entity.CourseMaterial;
import com.ragapi.service.course.gateway.CourseMaterialStoreGateway;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds the code names a question asks about (a method, annotation, tag or type) that appear
 * nowhere in the course's material. Such a name is either misspelled or not part of the course,
 * so the tutor says the material does not have it instead of handing a made-up API to a teacher.
 * Only names that look like code are checked: a plain topic word such as "Kubernetes" is left
 * to the scope and coverage checks.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CourseMaterialNameLookup {

    /** foo(), @Annotation, <prefix:tag>, a.b.c, camelCase, PascalCase with an inner capital. */
    private static final Pattern CODE_NAME = Pattern.compile(
            "@[A-Za-z_]\\w*"
                    + "|<\\s*[A-Za-z]+:[A-Za-z][\\w-]*"
                    + "|\\b[A-Za-z_]\\w*\\s*\\(\\s*\\)"
                    + "|\\b[A-Za-z_]\\w*(?:\\.[A-Za-z_]\\w*)+"
                    + "|\\b[a-z]+[A-Z]\\w*"
                    + "|\\b[A-Z][a-z0-9]+[A-Z]\\w*");

    private final CourseMaterialStoreGateway materialRepository;

    /** The code-like names in the question, written the way they would appear in material. */
    public static List<String> codeNames(String question) {
        Set<String> names = new LinkedHashSet<>();
        if (question == null) {
            return List.of();
        }
        Matcher matcher = CODE_NAME.matcher(question);
        while (matcher.find()) {
            String name = matcher.group()
                    .replaceAll("\\s*\\(\\s*\\)$", "")
                    .replaceFirst("^<\\s*", "")
                    .replaceFirst("^@", "");
            if (name.length() >= 4 && !name.contains("://")) {
                names.add(name);
            }
        }
        return List.copyOf(names);
    }

    /** Names from {@link #codeNames} that no visible material of the course contains. */
    public List<String> namesMissingFromCourse(String courseId, String classId, String question) {
        List<String> names = codeNames(question);
        if (names.isEmpty() || courseId == null || courseId.isBlank()) {
            return List.of();
        }
        List<String> texts = courseTexts(courseId.trim(), classId);
        // Without any material nothing can be said to be absent from it.
        if (texts.isEmpty()) {
            return List.of();
        }
        List<String> missing = new ArrayList<>(names);
        missing.removeIf(name -> texts.stream().anyMatch(text -> text.contains(normalize(name))));
        return List.copyOf(missing);
    }

    private static final long CACHE_MILLIS = 10 * 60 * 1000L;

    private record CachedTexts(List<String> texts, long loadedAt) {
    }

    private final java.util.concurrent.ConcurrentHashMap<String, CachedTexts> cache =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** The normalized text of every material the class can see, kept for a few minutes per course. */
    private List<String> courseTexts(String courseId, String classId) {
        String key = courseId.toUpperCase(Locale.ROOT) + "|" + (classId == null ? "" : classId.trim());
        CachedTexts cached = cache.get(key);
        long now = System.currentTimeMillis();
        if (cached != null && now - cached.loadedAt() < CACHE_MILLIS) {
            return cached.texts();
        }
        List<String> texts = new ArrayList<>();
        for (CourseMaterial material : materialRepository.findByCourseId(courseId)) {
            if (material.getContent() != null && !material.getContent().isBlank()
                    && isVisibleForClass(material, classId)) {
                texts.add(normalize(material.getContent()));
            }
        }
        List<String> loaded = List.copyOf(texts);
        cache.put(key, new CachedTexts(loaded, now));
        return loaded;
    }

    private static boolean isVisibleForClass(CourseMaterial material, String requestedClassId) {
        String materialClassId = material.getClassId();
        if (materialClassId == null || materialClassId.isBlank() || "null".equalsIgnoreCase(materialClassId)) {
            return true;
        }
        return requestedClassId != null && materialClassId.equalsIgnoreCase(requestedClassId.trim());
    }

    private static String normalize(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
    }
}
