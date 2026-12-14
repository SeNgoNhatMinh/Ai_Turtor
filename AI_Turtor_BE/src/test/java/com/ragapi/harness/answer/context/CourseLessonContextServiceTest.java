package com.ragapi.harness.answer.context;

import com.ragapi.dto.RagQueryIntent;
import com.ragapi.dto.cotraining.ChapterPreviewView;
import com.ragapi.dto.cotraining.ChapterOutlineView;
import com.ragapi.entity.CourseMaterial;
import com.ragapi.harness.curriculum.ChapterOutlineService;
import com.ragapi.harness.model.RetrievedCourseChunk;
import com.ragapi.harness.retrieval.CourseSearchContextLimitService;
import com.ragapi.service.course.gateway.CourseMaterialStoreGateway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CourseLessonContextServiceTest {

    @Mock CourseMaterialStoreGateway materialRepository;
    @Mock CourseSearchContextLimitService contextLimitService;
    @Mock ChapterOutlineService chapterOutlineService;

    @Test
    void explicitChapterSelectionDoesNotFallBackToGeneratedLessonTitle() {
        CourseLessonContextService service = new CourseLessonContextService(
                materialRepository, chapterOutlineService, null, contextLimitService);
        RagQueryIntent intent = RagQueryIntent.builder().chapterKey("missing-chapter").build();

        assertThat(service.resolve("Bắt đầu bài 6: Multicore Computers", "PRJ301", intent)).isNull();

        verify(chapterOutlineService).previewChapter("PRJ301", "missing-chapter", true);
        verify(chapterOutlineService, never()).previewChapterByTitle(
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    void pinLessonPreviewAppliesFinalBudgetAfterPreviewIsPinned() {
        ChapterPreviewView preview = ChapterPreviewView.builder()
                .courseId("PRJ301")
                .chapterKey("chapter-1")
                .title("Chapter")
                .hasMaterialContent(true)
                .excerpt("chapter preview")
                .primarySourceMaterialId("material-1")
                .build();
        CourseMaterial material = new CourseMaterial();
        material.setId("material-1");
        material.setCourseId("PRJ301");
        when(materialRepository.findMetadataById("material-1")).thenReturn(Optional.of(material));
        RetrievedCourseChunk retrieved = chunk("retrieved", "chapter-1", "Chapter", "material-1");
        RetrievedCourseChunk trimmed = chunk("trimmed", "chapter-1", "Chapter", "material-1");
        when(contextLimitService.applyBudget(anyList())).thenReturn(List.of(trimmed));
        CourseLessonContextService service = new CourseLessonContextService(
                materialRepository, null, null, contextLimitService);

        List<RetrievedCourseChunk> result = service.pinLessonPreviewChunk(preview, List.of(retrieved));

        assertThat(result).containsExactly(trimmed);
        verify(contextLimitService).applyBudget(org.mockito.ArgumentMatchers.argThat(pinned ->
                pinned.size() == 2 && pinned.get(0).content().equals("retrieved")
                        && pinned.get(1).content().contains("chapter preview")));
    }

    @Test
    void pinLessonPreviewDropsRankedChunksFromOtherChaptersAndDocuments() {
        ChapterPreviewView preview = ChapterPreviewView.builder()
                .courseId("PRJ301")
                .chapterKey("chapter-18")
                .title("Multicore Computers")
                .hasMaterialContent(true)
                .excerpt("selected chapter text")
                .primarySourceMaterialId("material-1")
                .build();
        CourseMaterial material = new CourseMaterial();
        material.setId("material-1");
        material.setCourseId("PRJ301");
        when(materialRepository.findMetadataById("material-1")).thenReturn(Optional.of(material));
        when(contextLimitService.applyBudget(anyList())).thenAnswer(invocation -> invocation.getArgument(0));
        CourseLessonContextService service = new CourseLessonContextService(
                materialRepository, null, null, contextLimitService);
        RetrievedCourseChunk rightChapter = chunk("chapter 18 text", "chapter-18", "Multicore Computers", "material-1");
        RetrievedCourseChunk wrongChapter = chunk("RAID and external memory", "chapter-6", "External Memory", "material-1");
        RetrievedCourseChunk wrongDocument = chunk("another book", "chapter-18", "Multicore Computers", "material-2");

        List<RetrievedCourseChunk> result = service.pinLessonPreviewChunk(
                preview, List.of(wrongChapter, wrongDocument, rightChapter));

        assertThat(result).hasSize(2);
        assertThat(result.get(1).content()).contains("selected chapter text");
        assertThat(result).extracting(RetrievedCourseChunk::content)
                .contains("chapter 18 text")
                .doesNotContain("RAID and external memory", "another book");
    }

    @Test
    void pinLessonPreviewDropsChunksWhenChapterMetadataIsMissing() {
        ChapterPreviewView preview = ChapterPreviewView.builder()
                .courseId("PRJ301")
                .chapterKey("chapter-18")
                .title("Multicore Computers")
                .hasMaterialContent(true)
                .excerpt("selected chapter text")
                .primarySourceMaterialId("material-1")
                .build();
        CourseMaterial material = new CourseMaterial();
        material.setId("material-1");
        material.setCourseId("PRJ301");
        when(materialRepository.findMetadataById("material-1")).thenReturn(Optional.of(material));
        when(contextLimitService.applyBudget(anyList())).thenAnswer(invocation -> invocation.getArgument(0));
        CourseLessonContextService service = new CourseLessonContextService(
                materialRepository, null, null, contextLimitService);

        List<RetrievedCourseChunk> result = service.pinLessonPreviewChunk(
                preview, List.of(chunk("unscoped", null, null, "material-1")));

        assertThat(result).hasSize(1);
        assertThat(result.get(0).content()).contains("selected chapter text");
    }

    @Test
    void missingPreviewSourceDoesNotReuseUnscopedRetrieval() {
        ChapterPreviewView preview = ChapterPreviewView.builder()
                .courseId("PRJ301")
                .chapterKey("chapter-18")
                .title("Multicore Computers")
                .hasMaterialContent(true)
                .excerpt("selected chapter text")
                .primarySourceMaterialId("missing-material")
                .build();
        CourseLessonContextService service = new CourseLessonContextService(
                materialRepository, null, null, contextLimitService);

        assertThat(service.pin(preview, List.of(
                chunk("unscoped retrieval", "chapter-6", "External Memory", "material-1")))).isEmpty();
    }

    @Test
    void selectedSectionRetainsItsEvidenceButNotSiblingSections() {
        ChapterPreviewView preview = ChapterPreviewView.builder()
                .courseId("PRJ301")
                .chapterKey("outline-4-2")
                .title("4.2 Cache Memory Principles")
                .hasMaterialContent(true)
                .excerpt("section introduction")
                .primarySourceMaterialId("material-1")
                .build();
        CourseMaterial material = new CourseMaterial();
        material.setId("material-1");
        material.setCourseId("PRJ301");
        when(materialRepository.findMetadataById("material-1")).thenReturn(Optional.of(material));
        CourseLessonContextService service = new CourseLessonContextService(
                materialRepository, null, null, contextLimitService);
        RetrievedCourseChunk matching = sectionChunk("cache hit and miss", "4.2 Cache Memory Principles");
        RetrievedCourseChunk sibling = sectionChunk("bus interconnection", "4.4 Bus Interconnection");

        List<RetrievedCourseChunk> pinned = service.pin(preview, List.of(sibling, matching));

        assertThat(pinned).extracting(RetrievedCourseChunk::content)
                .contains("cache hit and miss")
                .doesNotContain("bus interconnection");
        assertThat(pinned.get(0).content()).isEqualTo("cache hit and miss");
    }

    @Test
    void repeatedUnnumberedSectionTitleCannotPullEvidenceFromAnotherChapter() {
        ChapterPreviewView preview = ChapterPreviewView.builder()
                .courseId("PRJ301").chapterKey("outline-introduction-4")
                .title("Introduction").hasMaterialContent(true)
                .excerpt("selected introduction text")
                .primarySourceMaterialId("material-1").build();
        CourseMaterial material = new CourseMaterial();
        material.setId("material-1");
        material.setCourseId("PRJ301");
        when(materialRepository.findMetadataById("material-1")).thenReturn(Optional.of(material));
        CourseLessonContextService service = new CourseLessonContextService(
                materialRepository, null, null, contextLimitService);

        List<RetrievedCourseChunk> pinned = service.pin(preview,
                List.of(sectionChunk("unrelated introduction", "Introduction")));

        assertThat(pinned).hasSize(1);
        assertThat(pinned.get(0).content()).contains("selected introduction text");
    }

    @Test
    void indexedSectionIdRetainsUnnumberedLessonWithoutMixingSameTitle() {
        ChapterPreviewView preview = ChapterPreviewView.builder()
                .courseId("LANG").chapterKey("past-perfect").title("Past perfect")
                .hasMaterialContent(true).excerpt("earlier past event")
                .primarySourceMaterialId("grammar-book")
                .indexedChapterId("chapter-tenses").indexedChapterTitle("Verb Tenses")
                .indexedSectionId("section-current").build();
        CourseMaterial material = new CourseMaterial();
        material.setId("grammar-book");
        material.setCourseId("LANG");
        when(materialRepository.findMetadataById("grammar-book")).thenReturn(Optional.of(material));
        CourseLessonContextService service = new CourseLessonContextService(
                materialRepository, null, null, contextLimitService);
        RetrievedCourseChunk right = new RetrievedCourseChunk("earlier event explanation", 0.9,
                "grammar-book", "LANG", null, null, null, "PDF", "grammar-book",
                "chapter-tenses", "Verb Tenses", "section-current", "Past perfect",
                "right", 0, "CHUNK");
        RetrievedCourseChunk wrong = new RetrievedCourseChunk("unrelated same heading", 0.9,
                "grammar-book", "LANG", null, null, null, "PDF", "grammar-book",
                "chapter-exercises", "Exercises", "section-other", "Past perfect",
                "wrong", 0, "CHUNK");

        List<RetrievedCourseChunk> pinned = service.pin(preview, List.of(wrong, right));

        assertThat(pinned).extracting(RetrievedCourseChunk::content)
                .contains("earlier event explanation")
                .doesNotContain("unrelated same heading");
        assertThat(pinned.get(1).chapterId()).isEqualTo("chapter-tenses");
        assertThat(pinned.get(1).sectionId()).isEqualTo("section-current");
    }

    @Test
    void oversizedChapterRoadmapComesFromSameSourceAndStopsAtNextChapter() {
        ChapterPreviewView preview = ChapterPreviewView.builder()
                .courseId("PRJ301").chapterKey("chapter-4").title("Cache Memory")
                .hasMaterialContent(true).excerpt("source excerpt")
                .approxChars(45000).primarySourceMaterialId("material-1").build();
        when(contextLimitService.effectiveContextLimit()).thenReturn(6000);
        when(chapterOutlineService.suggestChapters("PRJ301")).thenReturn(List.of(
                outline("chapter-4", "Cache Memory", "material-1", 1, 10, 40),
                outline("section-4-1", "Memory hierarchy", "material-1", 2, 11, 20),
                outline("section-4-2", "Cache principles", "material-1", 2, 21, 30),
                outline("other-book", "Unrelated", "material-2", 2, 25, 29),
                outline("chapter-5", "Internal Memory", "material-1", 1, 41, 80)));
        CourseLessonContextService service = new CourseLessonContextService(
                materialRepository, chapterOutlineService, null, contextLimitService);

        assertThat(service.oversizedChapterSections(preview))
                .containsExactly("Memory hierarchy", "Cache principles");
    }

    @Test
    void shortParentExcerptIsStillAParentWhenItsSourceHasChildSections() {
        ChapterPreviewView preview = ChapterPreviewView.builder()
                .courseId("CSD201").chapterKey("chapter-3")
                .title("Fundamental Data Structures")
                .hasMaterialContent(true).excerpt("Contents: arrays, linked lists")
                .approxChars(350).primarySourceMaterialId("book-1").build();
        when(chapterOutlineService.suggestChapters("CSD201")).thenReturn(List.of(
                outline("chapter-3", "Fundamental Data Structures", "book-1", 1, 100, 146),
                outline("section-3-1", "3.1 Using Arrays", "book-1", 2, 104, 121),
                outline("section-3-2", "3.2 Singly Linked Lists", "book-1", 2, 122, 127),
                outline("chapter-4", "Other chapter", "book-1", 1, 147, 180)));
        CourseLessonContextService service = new CourseLessonContextService(
                materialRepository, chapterOutlineService, null, contextLimitService);

        assertThat(service.lessonScopeExceedsBudget(preview)).isTrue();
        assertThat(service.oversizedChapterSections(preview))
                .containsExactly("3.1 Using Arrays", "3.2 Singly Linked Lists");
    }

    @Test
    void plainLearningRequestResolvesUniqueSourceChapterRatherThanFirstChildExample() {
        ChapterPreviewView parent = ChapterPreviewView.builder()
                .courseId("CSD201").chapterKey("chapter-3")
                .title("Chapter 3: Fundamental Data Structures")
                .hasMaterialContent(true).excerpt("Chapter contents")
                .primarySourceMaterialId("book-1").build();
        when(chapterOutlineService.suggestChapters("CSD201")).thenReturn(List.of(
                outline("chapter-3", "Chapter 3: Fundamental Data Structures", "book-1", 1, 100, 146),
                outline("section-3-1", "3.1 Using Arrays", "book-1", 2, 104, 121)));
        when(chapterOutlineService.previewChapter("CSD201", "chapter-3", true)).thenReturn(parent);
        CourseLessonContextService service = new CourseLessonContextService(
                materialRepository, chapterOutlineService, null, contextLimitService);

        assertThat(service.resolve("Tôi muốn học về Fundamental Data Structures", "CSD201", null))
                .isSameAs(parent);
    }

    @Test
    void duplicateLearningTitlesAcrossDocumentsCannotChooseTheFirstBook() {
        when(chapterOutlineService.suggestChapters("LANG")).thenReturn(List.of(
                outline("book-a-intro", "Introduction", "book-a", 1, 1, 4),
                outline("book-b-intro", "Introduction", "book-b", 1, 1, 4)));
        CourseLessonContextService service = new CourseLessonContextService(
                materialRepository, chapterOutlineService, null, contextLimitService);

        ChapterPreviewView preview = service.resolve("I want to learn about Introduction", "LANG", null);

        assertThat(preview).isNotNull();
        assertThat(service.hasUsableLessonPreview(preview)).isFalse();
        verify(chapterOutlineService, never()).previewChapter(
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    void shortSectionDoesNotBecomeRoadmap() {
        ChapterPreviewView preview = ChapterPreviewView.builder()
                .courseId("PRJ301").chapterKey("section-4-2").title("Cache principles")
                .hasMaterialContent(true).excerpt("source excerpt")
                .approxChars(3000).primarySourceMaterialId("material-1").build();
        when(contextLimitService.effectiveContextLimit()).thenReturn(6000);
        CourseLessonContextService service = new CourseLessonContextService(
                materialRepository, chapterOutlineService, null, contextLimitService);

        assertThat(service.oversizedChapterSections(preview)).isEmpty();
        verify(chapterOutlineService).suggestChapters("PRJ301");
    }

    @Test
    void largeNewDocumentUsesIndexedSectionsWhenPersistedOutlineHasNoChildren() {
        ChapterPreviewView preview = ChapterPreviewView.builder()
                .courseId("LANG").chapterKey("verb-tenses").title("Verb Tenses")
                .hasMaterialContent(true).excerpt("source excerpt")
                .approxChars(32000).primarySourceMaterialId("grammar-book").build();
        when(contextLimitService.effectiveContextLimit()).thenReturn(6000);
        when(chapterOutlineService.suggestChapters("LANG")).thenReturn(List.of());
        when(chapterOutlineService.indexedSectionsForPreview(preview))
                .thenReturn(List.of("Past perfect", "Future continuous"));
        CourseLessonContextService service = new CourseLessonContextService(
                materialRepository, chapterOutlineService, null, contextLimitService);

        assertThat(service.oversizedChapterSections(preview))
                .containsExactly("Past perfect", "Future continuous");
    }

    private ChapterOutlineView outline(String key, String title, String materialId,
                                       int level, int start, int end) {
        return ChapterOutlineView.builder().chapterKey(key).title(title)
                .primarySourceMaterialId(materialId).tocLevel(level)
                .pageStart(start).pageEnd(end).build();
    }

    private RetrievedCourseChunk sectionChunk(String content, String sectionTitle) {
        return new RetrievedCourseChunk(content, 0.9, "material-1", "PRJ301", "PRJ301-01", null,
                "COURSE_SHARED", "COURSE_MATERIAL", "material-1", "chapter-4", "Chapter 4 Cache Memory",
                "section-" + sectionTitle, sectionTitle, "chunk-" + sectionTitle, 1, "CHUNK");
    }

    private RetrievedCourseChunk chunk(String content, String chapterId, String chapterTitle, String materialId) {
        return new RetrievedCourseChunk(
                content, 0.9, materialId, "PRJ301", "PRJ301-01", "teacher-1", "COURSE_SHARED",
                "COURSE_MATERIAL", materialId, chapterId, chapterTitle, null, null, "chunk-1", 0, "CHUNK");
    }
}
