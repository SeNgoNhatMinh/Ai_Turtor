package com.ragapi.harness.retrieval;

import com.ragapi.entity.CourseMaterial;
import com.ragapi.harness.model.RetrievedCourseChunk;
import com.ragapi.service.course.CourseMaterialChunkingService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CourseSectionExpansionServiceTest {
    @Test
    void repeatedTextDoesNotExpandToAnotherSection() {
        CourseMaterialChunkingService chunking = mock(CourseMaterialChunkingService.class);
        CourseMaterial material = new CourseMaterial();
        material.setId("material-1");
        material.setContent("Section one: repeated text\nSection two: repeated text");
        when(chunking.chunkHierarchically(material)).thenReturn(List.of(
                new CourseMaterialChunkingService.HierarchicalChunk(
                        "material-1", "chapter-1", "Chapter", "section-1", "One",
                        "Section one: repeated text", "chunk-1", 0, "repeated text"),
                new CourseMaterialChunkingService.HierarchicalChunk(
                        "material-1", "chapter-1", "Chapter", "section-2", "Two",
                        "Section two: repeated text", "chunk-2", 1, "repeated text")));
        RetrievedCourseChunk hit = new RetrievedCourseChunk(
                "repeated text", 0.9, "material-1", "COURSE", null, null, null,
                "COURSE_MATERIAL", "material-1", "chapter-1", "Chapter", "section-2", "Two",
                null, 1, "CHUNK");

        List<RetrievedCourseChunk> expanded = new CourseSectionExpansionService(chunking)
                .expand(List.of(hit), Map.of("material-1", material));

        assertThat(expanded.get(0).sectionId()).isEqualTo("section-2");
        assertThat(expanded.get(0).content()).startsWith("Section two:");
    }
}
