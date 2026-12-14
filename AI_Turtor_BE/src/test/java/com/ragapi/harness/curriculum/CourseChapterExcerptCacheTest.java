package com.ragapi.harness.curriculum;

import com.ragapi.harness.entity.CourseChapterOutline;
import com.ragapi.harness.repository.CourseChapterOutlineRepository;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CourseChapterExcerptCacheTest {

    @Test
    void oneSharedWordDoesNotPickAChapter() {
        CourseChapterOutlineRepository repository = mock(CourseChapterOutlineRepository.class);
        when(repository.findByCourseIdOrderByTitleAsc("PRO192")).thenReturn(List.of(
                CourseChapterOutline.builder().courseId("PRO192").chapterKey("cover")
                        .title("The Java® Language Specification").mentorExcerpt("Copyright Oracle").build(),
                CourseChapterOutline.builder().courseId("PRO192").chapterKey("ch3")
                        .title("Chapter 3: Writing Your First Servlet").mentorExcerpt("Servlet intro").build(),
                CourseChapterOutline.builder().courseId("PRO192").chapterKey("ch9")
                        .title("Chapter 9. Interfaces").mentorExcerpt("An interface declaration").build()));
        CourseChapterExcerptCache cache = new CourseChapterExcerptCache(repository);
        cache.loadCourse("PRO192");

        assertFalse(cache.match("PRO192", "Interface trong Java là gì?").isPresent());
        assertFalse(cache.match("PRO192", "Servlet là gì?").isPresent());
        assertEquals("ch9", cache.match("PRO192", "Interfaces trong Java là gì?").orElseThrow().chapterKey());
        assertFalse(cache.matchWholeTitle("PRO192", "Interfaces trong Java là gì?").isPresent());
        assertEquals("ch9", cache.matchWholeTitle("PRO192", "Học Chapter 9. Interfaces").orElseThrow().chapterKey());
    }

    @Test
    void oneCourseIsLoadedOnceAndSharedUntilTheMaterialIsReindexed() {
        CourseChapterOutlineRepository repository = mock(CourseChapterOutlineRepository.class);
        when(repository.findByCourseIdOrderByTitleAsc("PRJ301")).thenReturn(List.of(
                CourseChapterOutline.builder()
                        .courseId("PRJ301")
                        .chapterKey("servlet")
                        .title("Servlet lifecycle")
                        .mentorExcerpt("x".repeat(12_050))
                        .build(),
                CourseChapterOutline.builder()
                        .courseId("PRJ301")
                        .chapterKey("empty")
                        .title("Empty")
                        .mentorExcerpt("  ")
                        .build()
        ));
        CourseChapterExcerptCache cache = new CourseChapterExcerptCache(repository);

        cache.loadCourse("PRJ301");
        cache.loadCourse(" PRJ301 ");

        assertTrue(cache.isLoaded("PRJ301"));
        assertEquals(12_000, cache.excerpt("PRJ301", "servlet").orElseThrow().length());
        assertFalse(cache.excerpt("PRJ301", "empty").isPresent());
        assertEquals("servlet", cache.match("PRJ301", "Giải thích Servlet lifecycle").orElseThrow().chapterKey());
        verify(repository, times(1)).findByCourseIdOrderByTitleAsc("PRJ301");

        cache.evictCourse("PRJ301");
        assertFalse(cache.isLoaded("PRJ301"));
        cache.loadCourse("PRJ301");
        verify(repository, times(2)).findByCourseIdOrderByTitleAsc("PRJ301");
    }

    @Test
    void indexedChunksReplaceTheCourseWithoutReadingMongo() {
        CourseChapterOutlineRepository repository = mock(CourseChapterOutlineRepository.class);
        CourseChapterExcerptCache cache = new CourseChapterExcerptCache(repository);
        cache.replaceFromChunks("CSD203", List.of(
                new com.ragapi.harness.model.RetrievedCourseChunk(
                        "loop body", 1.0, "material-1", "CSD203", null, null, null,
                        "PDF", "material-1", "algorithm-analysis", "Algorithm Analysis",
                        null, null, null, 0, "CHUNK", "en", List.of()),
                new com.ragapi.harness.model.RetrievedCourseChunk(
                        "vietnamese duplicate", 1.0, "material-1", "CSD203", null, null, null,
                        "PDF", "material-1", "algorithm-analysis", "Algorithm Analysis",
                        null, null, "source-chunk-vi", 1, "CHUNK", "vi", List.of())
        ));

        assertTrue(cache.isLoaded("CSD203"));
        assertEquals(1, cache.chapters("CSD203").size());
        assertEquals("loop body", cache.excerpt("CSD203", "algorithm-analysis").orElseThrow());
        verify(repository, times(0)).findByCourseIdOrderByTitleAsc("CSD203");
    }

    @Test
    void indexedSectionExcerptsWorkAcrossUnrelatedDisciplines() {
        CourseChapterExcerptCache cache = new CourseChapterExcerptCache(mock(CourseChapterOutlineRepository.class));
        cache.replaceFromChunks("MATH", List.of(
                indexed("MATH", "math-book", "Integration", "Substitution method", 0,
                        "Replace the inner expression with a new variable."),
                indexed("MATH", "math-book", "Integration", "Substitution method", 1,
                        "Transform the differential and integrate.")));
        cache.replaceFromChunks("LANG", List.of(
                indexed("LANG", "grammar-book", "Verb Tenses", "Past perfect", 0,
                        "Use the past perfect for an earlier past event.")));

        assertTrue(cache.excerpt("MATH", "substitution-method").orElseThrow()
                .contains("Transform the differential"));
        assertTrue(cache.excerpt("LANG", "past-perfect").orElseThrow()
                .contains("earlier past event"));
        assertFalse(cache.excerpt("MATH", "past-perfect").isPresent());
        assertEquals(List.of("Substitution method"),
                cache.sectionsUnder("MATH", "math-book", "Integration"));
        assertEquals(List.of("Past perfect"),
                cache.sectionsUnder("LANG", "grammar-book", "Verb Tenses"));
        assertTrue(cache.find("MATH", "substitution-method").orElseThrow().totalChars()
                >= cache.excerpt("MATH", "substitution-method").orElseThrow().length() - 2);
    }

    @Test
    void repeatedSectionTitleIsWithheldUntilItsSourceIdentityIsKnown() {
        CourseChapterExcerptCache cache = new CourseChapterExcerptCache(mock(CourseChapterOutlineRepository.class));
        cache.replaceFromChunks("SCI", List.of(
                indexed("SCI", "book-a", "Matter", "Introduction", 0, "Atoms and molecules."),
                indexed("SCI", "book-b", "Cells", "Introduction", 0, "Cell membranes and nuclei."),
                indexed("OTHER", "book-c", "Ecology", "Food webs", 0, "Unrelated course.")));

        assertTrue(cache.hasAmbiguousTitle("SCI", "introduction"));
        assertFalse(cache.excerpt("SCI", "introduction").isPresent());
        assertFalse(cache.match("SCI", "Introduction").isPresent());
        assertFalse(cache.sectionsUnder("SCI", "book-a", "Matter").contains("Introduction"));
        assertFalse(cache.excerpt("SCI", "food-webs").isPresent());
    }

    @Test
    void nativeVietnameseSourceIsNotMistakenForTranslatedDuplicate() {
        CourseChapterExcerptCache cache = new CourseChapterExcerptCache(mock(CourseChapterOutlineRepository.class));
        cache.replaceFromChunks("SOC", List.of(
                new com.ragapi.harness.model.RetrievedCourseChunk(
                        "Khái niệm và ví dụ từ tài liệu gốc.", 1.0, "book-vi", "SOC",
                        null, null, null, "PDF", "book-vi", "ch-1", "Lý thuyết xã hội",
                        "sec-1", "Khái niệm", "book-vi-chunk-1", 0, "CHUNK", "vi", List.of())));

        assertTrue(cache.excerpt("SOC", "khai-niem").orElseThrow().contains("tài liệu gốc"));
    }

    private com.ragapi.harness.model.RetrievedCourseChunk indexed(
            String course, String material, String chapter, String section, int index, String text) {
        return new com.ragapi.harness.model.RetrievedCourseChunk(
                text, 1.0, material, course, null, null, null, "PDF", material,
                material + ":" + chapter, chapter, material + ":" + chapter + ":" + section,
                section, material + ":" + index, index, "CHUNK", "en", List.of());
    }
}
