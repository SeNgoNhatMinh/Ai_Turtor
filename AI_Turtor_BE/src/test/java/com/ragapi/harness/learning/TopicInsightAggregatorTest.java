package com.ragapi.harness.learning;

import com.ragapi.entity.CourseEnrollment;
import com.ragapi.harness.entity.StudentCourseMemory;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class TopicInsightAggregatorTest {

    @Test
    void ranksSharedTopicsFirstMergesCaseVariantsAndDropsMetaEntries() {
        List<CourseEnrollment> enrollments = List.of(
                enrollment("s1", "An"), enrollment("s2", "Bình"), enrollment("s3", "Chi"), enrollment("s4", "Dũng"));
        Map<String, StudentCourseMemory> memories = new LinkedHashMap<>();
        put(memories, memory("s1", List.of("Vòng lặp for", "Tóm tắt các câu hỏi gần đây"), List.of(),
                List.of("Đào sâu: vòng lặp for với biến đếm trong Java", "Học sinh đã nộp bài. Hãy sửa bài.")));
        put(memories, memory("s2", List.of("vòng  lặp for", "JSP"), List.of("Vòng lặp for"), List.of()));
        // "Code debugging" was a default label, not evidence of a weakness.
        put(memories, memory("s3", List.of("AI Learning Improvement Plan", "Code debugging"), List.of(), List.of()));

        Map<String, Object> result = TopicInsightAggregator.aggregate(new TopicInsightAggregator.Input(enrollments, memories));

        assertThat(result.get("studentCount")).isEqualTo(4);
        assertThat(result.get("studentsWithSignals")).isEqualTo(2);
        assertThat(result.get("filteredNoiseCount")).isEqualTo(3);

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> topics = (List<Map<String, Object>>) result.get("topics");
        assertThat(topics).extracting(topic -> topic.get("topic")).containsExactly("Vòng lặp for", "JSP");

        Map<String, Object> debugging = topics.get(0);
        assertThat(debugging.get("studentCount")).isEqualTo(2);
        assertThat(debugging.get("share")).isEqualTo(50.0);
        assertThat(debugging.get("severity")).isEqualTo(TopicInsightAggregator.SEVERITY_HIGH);
        assertThat(debugging.get("recoveringCount")).isEqualTo(1);
        assertThat(debugging.get("sampleQuestions")).isEqualTo(List.of("vòng lặp for với biến đếm trong Java"));

        assertThat(topics.get(1).get("severity")).isEqualTo(TopicInsightAggregator.SEVERITY_INDIVIDUAL);
    }

    @Test
    void severityScalesWithClassSize() {
        assertThat(TopicInsightAggregator.severity(1, 4)).isEqualTo(TopicInsightAggregator.SEVERITY_INDIVIDUAL);
        assertThat(TopicInsightAggregator.severity(2, 40)).isEqualTo(TopicInsightAggregator.SEVERITY_MEDIUM);
        assertThat(TopicInsightAggregator.severity(2, 5)).isEqualTo(TopicInsightAggregator.SEVERITY_HIGH);
        assertThat(TopicInsightAggregator.severity(5, 60)).isEqualTo(TopicInsightAggregator.SEVERITY_HIGH);
    }

    private static CourseEnrollment enrollment(String id, String name) {
        CourseEnrollment enrollment = new CourseEnrollment();
        enrollment.setStudentId(id);
        enrollment.setStudentName(name);
        enrollment.setCourseId("PRJ301");
        enrollment.setClassId("SE1840");
        return enrollment;
    }

    private static StudentCourseMemory memory(String studentId, List<String> weak, List<String> learned, List<String> questions) {
        return StudentCourseMemory.builder()
                .studentId(studentId)
                .courseId("PRJ301")
                .classId("SE1840")
                .weakTopics(weak)
                .learnedTopics(learned)
                .recentQuestions(questions)
                .updatedAt(LocalDateTime.now())
                .build();
    }

    private static void put(Map<String, StudentCourseMemory> memories, StudentCourseMemory memory) {
        memories.put(TopicInsightAggregator.memoryKey(memory), memory);
    }
}
