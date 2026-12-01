package com.ragapi.harness.learning;

import com.ragapi.entity.CourseEnrollment;
import com.ragapi.harness.entity.StudentCourseMemory;
import com.ragapi.harness.entity.StudentWeakTopic;

import java.text.Normalizer;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Turns per-student course memories into a ranked "which topics does this class struggle with" view.
 *
 * <p>Pure function over already-loaded data so it can be unit tested without repositories.
 */
final class TopicInsightAggregator {

    static final String SEVERITY_HIGH = "HIGH";
    static final String SEVERITY_MEDIUM = "MEDIUM";
    static final String SEVERITY_INDIVIDUAL = "INDIVIDUAL";

    private static final int MAX_TOPIC_LENGTH = 80;
    private static final int MAX_SAMPLE_QUESTIONS = 3;
    private static final int MAX_QUESTION_LENGTH = 160;
    private static final int MAX_STUDENTS_NEEDING_HELP = 5;

    /** Entries the memory writer stores as "weak topics" that are really plan titles or meta notes. */
    private static final List<Pattern> NOISE_PATTERNS = List.of(
            Pattern.compile("improvement plan", Pattern.CASE_INSENSITIVE),
            Pattern.compile("^ai learning", Pattern.CASE_INSENSITIVE),
            Pattern.compile("^tóm tắt", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE),
            Pattern.compile("câu hỏi gần đây", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE),
            Pattern.compile("^(cải thiện|nắm vững|ôn tập|luyện tập)\\s", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)
    );

    /** Prompts the app sends on the student's behalf; they are not questions the student typed. */
    private static final List<String> SYSTEM_PROMPT_PREFIXES = List.of(
            "học sinh đã", "hãy ", "ôn lại sau", "tạo quiz", "giải thích lại"
    );

    private TopicInsightAggregator() {
    }

    record Input(List<CourseEnrollment> enrollments, Map<String, StudentCourseMemory> memoriesByStudentCourse) {
    }

    static Map<String, Object> aggregate(Input input) {
        Map<String, CourseEnrollment> students = new LinkedHashMap<>();
        for (CourseEnrollment enrollment : input.enrollments()) {
            if (enrollment == null || isBlank(enrollment.getStudentId())) continue;
            students.putIfAbsent(key(enrollment.getStudentId(), enrollment.getCourseId()), enrollment);
        }

        Map<String, TopicBucket> buckets = new LinkedHashMap<>();
        Map<String, List<String>> topicsByStudent = new LinkedHashMap<>();
        int filtered = 0;
        int studentsWithSignals = 0;
        LocalDateTime latest = null;

        for (Map.Entry<String, CourseEnrollment> entry : students.entrySet()) {
            StudentCourseMemory memory = input.memoriesByStudentCourse().get(entry.getKey());
            if (memory == null) continue;
            CourseEnrollment student = entry.getValue();

            Set<String> learnedKeys = new LinkedHashSet<>();
            for (String learned : safe(memory.getLearnedTopics())) {
                String clean = cleanTopic(learned);
                if (clean != null) learnedKeys.add(topicKey(clean));
            }

            Map<String, String> weakForStudent = new LinkedHashMap<>();
            Map<String, List<String>> termsForStudent = new HashMap<>();
            for (StudentWeakTopic detail : safe(memory.getWeakTopicDetails())) {
                String label = firstNonBlank(detail.getCanonicalTopic(), detail.getTopic());
                String clean = cleanTopic(label);
                if (clean == null) {
                    if (!isBlank(label)) filtered++;
                    continue;
                }
                weakForStudent.putIfAbsent(topicKey(clean), clean);
                termsForStudent.computeIfAbsent(topicKey(clean), ignored -> new ArrayList<>())
                        .addAll(safe(detail.getSourceTerms()));
            }
            for (String raw : safe(memory.getWeakTopics())) {
                String clean = cleanTopic(raw);
                if (clean == null) {
                    if (!isBlank(raw)) filtered++;
                    continue;
                }
                weakForStudent.putIfAbsent(topicKey(clean), clean);
            }
            if (weakForStudent.isEmpty()) continue;

            studentsWithSignals++;
            LocalDateTime updatedAt = memory.getUpdatedAt() != null ? memory.getUpdatedAt() : memory.getCreatedAt();
            if (updatedAt != null && (latest == null || updatedAt.isAfter(latest))) latest = updatedAt;

            List<String> questions = studentQuestions(memory.getRecentQuestions());
            topicsByStudent.put(entry.getKey(), new ArrayList<>(weakForStudent.values()));

            for (Map.Entry<String, String> weak : weakForStudent.entrySet()) {
                TopicBucket bucket = buckets.computeIfAbsent(weak.getKey(), ignored -> new TopicBucket());
                bucket.labelVotes.merge(weak.getValue(), 1, Integer::sum);
                bucket.students.add(studentSummary(student, updatedAt));
                if (learnedKeys.contains(weak.getKey())) bucket.recovering++;
                if (updatedAt != null && (bucket.lastSeenAt == null || updatedAt.isAfter(bucket.lastSeenAt))) {
                    bucket.lastSeenAt = updatedAt;
                }
                List<String> terms = new ArrayList<>(termsForStudent.getOrDefault(weak.getKey(), List.of()));
                terms.add(weak.getValue());
                bucket.sourceTerms.addAll(termsForStudent.getOrDefault(weak.getKey(), List.of()));
                for (String question : questions) {
                    if (bucket.sampleQuestions.size() >= MAX_SAMPLE_QUESTIONS) break;
                    if (mentionsAny(question, terms)) bucket.sampleQuestions.add(question);
                }
            }
        }

        int studentCount = students.size();
        List<Map<String, Object>> topics = buckets.values().stream()
                .sorted(Comparator.comparingInt((TopicBucket bucket) -> bucket.students.size()).reversed()
                        .thenComparing(bucket -> bucket.lastSeenAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .map(bucket -> bucket.toMap(studentCount))
                .toList();

        List<Map<String, Object>> studentsNeedingHelp = topicsByStudent.entrySet().stream()
                .sorted(Comparator.comparingInt((Map.Entry<String, List<String>> item) -> item.getValue().size()).reversed())
                .limit(MAX_STUDENTS_NEEDING_HELP)
                .map(item -> {
                    Map<String, Object> summary = studentSummary(students.get(item.getKey()), null);
                    summary.put("weakTopicCount", item.getValue().size());
                    summary.put("topics", item.getValue());
                    return summary;
                })
                .toList();

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("studentCount", studentCount);
        result.put("studentsWithSignals", studentsWithSignals);
        result.put("topicCount", topics.size());
        result.put("filteredNoiseCount", filtered);
        result.put("updatedAt", latest);
        result.put("topics", topics);
        result.put("studentsNeedingHelp", studentsNeedingHelp);
        return result;
    }

    static String severity(int affected, int classSize) {
        double share = classSize > 0 ? (double) affected / classSize : 0;
        if (affected >= 5 || (affected >= 2 && share >= 0.3)) return SEVERITY_HIGH;
        if (affected >= 2) return SEVERITY_MEDIUM;
        return SEVERITY_INDIVIDUAL;
    }

    static String cleanTopic(String raw) {
        if (raw == null) return null;
        String value = raw.replaceAll("\\s+", " ").trim();
        if (value.length() < 2 || value.length() > MAX_TOPIC_LENGTH) return null;
        for (Pattern pattern : NOISE_PATTERNS) {
            if (pattern.matcher(value).find()) return null;
        }
        return value;
    }

    static List<String> studentQuestions(List<String> recentQuestions) {
        List<String> result = new ArrayList<>();
        for (String raw : safe(recentQuestions)) {
            if (isBlank(raw)) continue;
            String firstLine = raw.strip().split("\\R", 2)[0].trim();
            String lower = firstLine.toLowerCase(Locale.ROOT);
            if (SYSTEM_PROMPT_PREFIXES.stream().anyMatch(lower::startsWith)) continue;
            firstLine = firstLine.replaceFirst("(?iu)^(đào sâu|hỏi thêm)\\s*:\\s*", "");
            if (firstLine.length() < 4) continue;
            if (firstLine.length() > MAX_QUESTION_LENGTH) {
                firstLine = firstLine.substring(0, MAX_QUESTION_LENGTH - 1).trim() + "…";
            }
            result.add(firstLine);
        }
        return result;
    }

    private static boolean mentionsAny(String question, List<String> terms) {
        String haystack = fold(question);
        return terms.stream()
                .filter(Objects::nonNull)
                .map(TopicInsightAggregator::fold)
                .filter(term -> term.length() >= 3)
                .anyMatch(haystack::contains);
    }

    private static Map<String, Object> studentSummary(CourseEnrollment student, LocalDateTime updatedAt) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("studentId", student.getStudentId());
        summary.put("studentCode", student.getStudentCode());
        summary.put("name", firstNonBlank(student.getStudentName(), student.getStudentEmail(), student.getStudentId()));
        summary.put("email", student.getStudentEmail());
        summary.put("classId", student.getClassId());
        if (updatedAt != null) summary.put("updatedAt", updatedAt);
        return summary;
    }

    private static String topicKey(String topic) {
        return fold(topic);
    }

    private static String fold(String value) {
        String lower = value.toLowerCase(Locale.ROOT).replace('đ', 'd');
        return Normalizer.normalize(lower, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replaceAll("[^a-z0-9]+", " ")
                .trim();
    }

    private static String key(String studentId, String courseId) {
        return studentId + "::" + (courseId == null ? "" : courseId);
    }

    static String memoryKey(StudentCourseMemory memory) {
        return key(memory.getStudentId(), memory.getCourseId());
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (!isBlank(value)) return value;
        }
        return null;
    }

    private static <T> List<T> safe(List<T> values) {
        return values == null ? List.of() : values;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static final class TopicBucket {
        private final Map<String, Integer> labelVotes = new LinkedHashMap<>();
        private final List<Map<String, Object>> students = new ArrayList<>();
        private final Set<String> sourceTerms = new LinkedHashSet<>();
        private final Set<String> sampleQuestions = new LinkedHashSet<>();
        private int recovering;
        private LocalDateTime lastSeenAt;

        private Map<String, Object> toMap(int classSize) {
            String label = labelVotes.entrySet().stream()
                    .max(Map.Entry.comparingByValue())
                    .map(Map.Entry::getKey)
                    .orElse("");
            int affected = students.size();
            Map<String, Object> topic = new LinkedHashMap<>();
            topic.put("topic", label);
            topic.put("studentCount", affected);
            topic.put("share", classSize > 0 ? Math.round(affected * 1000.0 / classSize) / 10.0 : 0.0);
            topic.put("severity", severity(affected, classSize));
            topic.put("recoveringCount", recovering);
            topic.put("lastSeenAt", lastSeenAt);
            topic.put("sourceTerms", sourceTerms.stream().limit(6).toList());
            topic.put("sampleQuestions", List.copyOf(sampleQuestions));
            topic.put("students", students);
            return topic;
        }
    }
}
