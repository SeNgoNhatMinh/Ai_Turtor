package com.ragapi.service.course.indexing;

import com.ragapi.entity.CourseMaterial;
import com.ragapi.harness.curriculum.ChapterOutlineService;
import com.ragapi.harness.curriculum.CourseIndexedChunkLoader;
import com.ragapi.harness.review.CourseMaterialChangedEvent;
import com.ragapi.service.course.CourseMaterialBilingualIndexService;
import com.ragapi.service.course.CourseMaterialChunkingService;
import com.ragapi.service.course.gateway.CourseMaterialIndexGateway;
import com.ragapi.service.course.gateway.CourseMaterialStoreGateway;
import com.ragapi.service.llm.VisualVectorService;
import com.ragapi.service.notification.RealtimeEventService;
import com.ragapi.service.pdf.PdfExtractionService;
import com.ragapi.service.pdf.PdfStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Indexing a material tells the answer cache, so answers that relied on the old version are not reused. */
class CourseMaterialIndexExecutorEventTest {

    private CourseMaterialChunkingService chunkingService;
    private CourseMaterialIndexGateway vectorService;
    private CourseMaterialBilingualIndexService bilingualIndexService;
    private ApplicationEventPublisher events;
    private CourseMaterialIndexExecutor executor;

    @BeforeEach
    void setUp() {
        chunkingService = mock(CourseMaterialChunkingService.class);
        vectorService = mock(CourseMaterialIndexGateway.class);
        bilingualIndexService = mock(CourseMaterialBilingualIndexService.class);
        events = mock(ApplicationEventPublisher.class);
        executor = new CourseMaterialIndexExecutor(
                mock(CourseMaterialStoreGateway.class),
                chunkingService,
                vectorService,
                mock(PdfExtractionService.class),
                mock(PdfStorageService.class),
                mock(RealtimeEventService.class),
                mock(ChapterOutlineService.class),
                mock(VisualVectorService.class),
                bilingualIndexService,
                mock(CourseIndexedChunkLoader.class));
        executor.setEvents(events);
    }

    private static CourseMaterial material() {
        CourseMaterial material = new CourseMaterial();
        material.setId("mat-1");
        material.setCourseId("PRJ301");
        material.setTeacherId("teacher-1");
        material.setSourceType("TEXT");
        material.setContent("Servlet xử lý HTTP request trong web container.");
        return material;
    }

    @Test
    void anIndexedMaterialIsAnnounced() throws Exception {
        CourseMaterial material = material();
        when(chunkingService.chunkHierarchically(material)).thenReturn(List.of(
                new CourseMaterialChunkingService.HierarchicalChunk("doc", null, null, null, null,
                        material.getContent(), "mat-1-c0", 0, material.getContent())));
        when(bilingualIndexService.createVietnameseRepresentations(any())).thenReturn(List.of());
        when(bilingualIndexService.failedEnglishChunkIds(any(), any())).thenReturn(List.of());

        executor.indexAndMark(material);

        verify(events).publishEvent(new CourseMaterialChangedEvent("PRJ301", "mat-1", CourseMaterialChangedEvent.INDEXED));
    }

    @Test
    void aFailedIndexIsNotAnnouncedAsIndexed() throws Exception {
        CourseMaterial material = material();
        when(chunkingService.chunkHierarchically(material)).thenReturn(List.of(
                new CourseMaterialChunkingService.HierarchicalChunk("doc", null, null, null, null,
                        material.getContent(), "mat-1-c0", 0, material.getContent())));
        when(bilingualIndexService.createVietnameseRepresentations(any())).thenReturn(List.of());
        when(bilingualIndexService.failedEnglishChunkIds(any(), any())).thenReturn(List.of());
        doThrow(new IllegalStateException("elasticsearch down")).when(vectorService).indexHierarchicalChunks(
                any(), any(), any(), any(), any(), any(), any(), any(), any());

        assertThrows(IllegalStateException.class, () -> executor.indexAndMark(material));

        verifyNoInteractions(events);
    }

    @Test
    void aFailingListenerDoesNotFailIndexing() throws Exception {
        CourseMaterial material = material();
        when(chunkingService.chunkHierarchically(material)).thenReturn(List.of(
                new CourseMaterialChunkingService.HierarchicalChunk("doc", null, null, null, null,
                        material.getContent(), "mat-1-c0", 0, material.getContent())));
        when(bilingualIndexService.createVietnameseRepresentations(any())).thenReturn(List.of());
        when(bilingualIndexService.failedEnglishChunkIds(any(), any())).thenReturn(List.of());
        doThrow(new IllegalStateException("listener failed")).when(events).publishEvent(any(Object.class));

        executor.indexAndMark(material);

        verify(events).publishEvent(any(Object.class));
    }
}
