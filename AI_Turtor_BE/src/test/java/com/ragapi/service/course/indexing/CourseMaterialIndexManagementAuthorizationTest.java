package com.ragapi.service.course.indexing;
import com.ragapi.service.course.CourseMaterialAccessPolicy;
import com.ragapi.service.llm.VisualVectorService;
import com.ragapi.service.pdf.PdfPageRenderService;
import com.ragapi.service.pdf.PdfStorageService;
import com.ragapi.harness.cotraining.ExpertCoTrainingService;
import com.ragapi.harness.learning.HumanLearningService;

import com.ragapi.service.course.gateway.CourseMaterialIndexGateway;
import com.ragapi.entity.CourseMaterial;
import com.ragapi.service.course.gateway.CourseMaterialStoreGateway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CourseMaterialIndexManagementAuthorizationTest {

    private CourseMaterialStoreGateway repository;
    private CourseMaterialIndexGateway vectorService;
    private VisualVectorService visualVectorService;
    private CourseMaterialIndexManagementService service;

    @BeforeEach
    void setUp() {
        repository = mock(CourseMaterialStoreGateway.class);
        vectorService = mock(CourseMaterialIndexGateway.class);
        visualVectorService = mock(VisualVectorService.class);
        service = new CourseMaterialIndexManagementService(
                repository,
                vectorService,
                mock(PdfStorageService.class),
                mock(PdfPageRenderService.class),
                visualVectorService,
                new CourseMaterialAccessPolicy(),
                mock(HumanLearningService.class),
                mock(ExpertCoTrainingService.class),
                mock(CourseMaterialIndexExecutor.class),
                new ReindexProgressTracker(),
                new ReindexCancellation()
        );
    }

    @Test
    void teacherCannotDeleteMainMaterial() {
        CourseMaterial mainMaterial = material("main-1", "teacher-1", "ADMIN", "COURSE_SHARED");
        when(repository.findById("main-1")).thenReturn(Optional.of(mainMaterial));

        assertThrows(SecurityException.class,
                () -> service.deleteMaterial("PRJ301", "main-1", "teacher-1", "TEACHER"));

        verifyNoInteractions(vectorService, visualVectorService);
        verify(repository, never()).deleteById("main-1");
    }

    @Test
    void teacherCanDeleteOnlyTheirOwnClassMaterial() throws Exception {
        CourseMaterial ownMaterial = material("own-1", "teacher-1", "TEACHER", "CLASS_SECTION");
        when(repository.findById("own-1")).thenReturn(Optional.of(ownMaterial));
        when(vectorService.deleteChunksByMaterialId("own-1")).thenReturn(3L);
        when(visualVectorService.deleteMaterial("own-1")).thenReturn(2L);

        var result = service.deleteMaterial("PRJ301", "own-1", "teacher-1", "TEACHER");

        assertEquals("DELETED", result.get("status"));
        assertEquals(3L, result.get("deletedChunks"));
        verify(repository).deleteById("own-1");
    }

    /** Answers cached from a deleted material must not be served as checked any more. */
    @Test
    void deletingAMaterialTellsTheAnswerCache() throws Exception {
        org.springframework.context.ApplicationEventPublisher events =
                mock(org.springframework.context.ApplicationEventPublisher.class);
        service.setEvents(events);
        CourseMaterial ownMaterial = material("own-1", "teacher-1", "TEACHER", "CLASS_SECTION");
        when(repository.findById("own-1")).thenReturn(Optional.of(ownMaterial));

        service.deleteMaterial("PRJ301", "own-1", "teacher-1", "TEACHER");

        verify(events).publishEvent(new com.ragapi.harness.review.CourseMaterialChangedEvent(
                "PRJ301", "own-1", com.ragapi.harness.review.CourseMaterialChangedEvent.DELETED));
    }

    @Test
    void aDeniedDeleteTellsTheAnswerCacheNothing() {
        org.springframework.context.ApplicationEventPublisher events =
                mock(org.springframework.context.ApplicationEventPublisher.class);
        service.setEvents(events);
        when(repository.findById("main-1")).thenReturn(Optional.of(material("main-1", "teacher-1", "ADMIN", "COURSE_SHARED")));

        assertThrows(SecurityException.class,
                () -> service.deleteMaterial("PRJ301", "main-1", "teacher-1", "TEACHER"));

        verifyNoInteractions(events);
    }

    private CourseMaterial material(
            String id,
            String teacherId,
            String uploadedByRole,
            String materialScope
    ) {
        CourseMaterial material = new CourseMaterial();
        material.setId(id);
        material.setCourseId("PRJ301");
        material.setTeacherId(teacherId);
        material.setUploadedByRole(uploadedByRole);
        material.setMaterialScope(materialScope);
        return material;
    }
}
