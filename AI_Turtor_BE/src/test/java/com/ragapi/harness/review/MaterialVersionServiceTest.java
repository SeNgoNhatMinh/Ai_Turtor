package com.ragapi.harness.review;

import com.ragapi.entity.CourseMaterial;
import com.ragapi.harness.model.RetrievedCourseChunk;
import com.ragapi.repository.CourseMaterialRepository;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MaterialVersionServiceTest {

    private final CourseMaterialRepository repository = mock(CourseMaterialRepository.class);
    private final MaterialVersionService service = new MaterialVersionService(repository);

    private static CourseMaterial material(String id, String hash, LocalDateTime indexedAt) {
        CourseMaterial material = new CourseMaterial();
        material.setId(id);
        material.setContentHash(hash);
        material.setIndexedAt(indexedAt);
        return material;
    }

    private static RetrievedCourseChunk chunk(String materialId) {
        return new RetrievedCourseChunk("text", 0.9, materialId, "CEA201", "", "t1", "COURSE", "PDF",
                null, null, null, null, null, materialId + "-c1", 0, null, "vi", List.of());
    }

    @Test
    void aVersionIsTheContentHashAndWhenItWasIndexed() {
        assertThat(MaterialVersionService.versionOf(material("m1", "abc", LocalDateTime.parse("2026-12-01T10:00"))))
                .isEqualTo("abc@2026-12-01T10:00");
        assertThat(MaterialVersionService.versionOf(material("m1", null, null))).isEqualTo("-@-");
        assertThat(MaterialVersionService.versionOf(null)).isEqualTo(MaterialVersionService.MISSING);
    }

    @Test
    void theVersionsOfAnAnswerAreThoseOfTheMaterialsItsChunksComeFrom() {
        Map<String, String> versions = MaterialVersionService.versionsOf(
                List.of(chunk("m2"), chunk("m1"), chunk("m1")),
                Map.of("m1", material("m1", "h1", LocalDateTime.parse("2026-12-01T10:00"))));

        assertThat(versions).containsExactly(
                Map.entry("m1", "h1@2026-12-01T10:00"),
                Map.entry("m2", MaterialVersionService.MISSING));
    }

    @Test
    void unchangedOnlyWhileEveryRecordedMaterialHasTheSameVersion() {
        LocalDateTime indexed = LocalDateTime.parse("2026-12-01T10:00");
        when(repository.findAllByIdWithoutContent(any())).thenReturn(List.of(
                material("m1", "h1", indexed), material("m2", "h2", indexed)));

        assertThat(service.unchanged(Map.of("m1", "h1@2026-12-01T10:00", "m2", "h2@2026-12-01T10:00"))).isTrue();
        assertThat(service.unchanged(Map.of("m1", "h0@2026-12-01T10:00"))).isFalse();
    }

    @Test
    void aReindexedMaterialIsAChangeEvenWithTheSameText() {
        when(repository.findAllByIdWithoutContent(any())).thenReturn(List.of(
                material("m1", "h1", LocalDateTime.parse("2026-12-12T09:00"))));

        assertThat(service.unchanged(Map.of("m1", "h1@2026-12-01T10:00"))).isFalse();
    }

    @Test
    void aDeletedMaterialIsAChange() {
        when(repository.findAllByIdWithoutContent(any())).thenReturn(List.of());

        assertThat(service.unchanged(Map.of("m1", "h1@2026-12-01T10:00"))).isFalse();
    }

    @Test
    void anAnswerWithoutRecordedVersionsIsNeverUnchanged() {
        assertThat(service.unchanged(Map.of())).isFalse();
        assertThat(service.unchanged(null)).isFalse();
        assertThat(service.unchanged(Map.of("m1", MaterialVersionService.MISSING))).isFalse();
        verify(repository, never()).findAllByIdWithoutContent(any());
    }
}
