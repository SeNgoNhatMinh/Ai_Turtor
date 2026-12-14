package com.ragapi.harness.curriculum;
import com.ragapi.service.course.CourseMaterialChunkingService;
import com.ragapi.service.course.HtmlSectionMediaService;
import com.ragapi.service.pdf.PdfExtractionService;
import com.ragapi.service.pdf.PdfStorageService;

import com.ragapi.dto.cotraining.ChapterPreviewView;
import com.ragapi.dto.cotraining.ConfirmChaptersRequest;
import com.ragapi.harness.entity.CourseChapterOutline;
import com.ragapi.entity.CourseMaterial;
import com.ragapi.entity.MaterialTocEntry;
import com.ragapi.harness.repository.CourseChapterOutlineRepository;
import com.ragapi.repository.CourseMaterialRepository;
import com.ragapi.harness.curriculum.CourseChapterExcerptCache;
import com.ragapi.harness.repository.GoldQaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.mockito.Mockito.atLeast;

@ExtendWith(MockitoExtension.class)
class ChapterOutlineServiceTest {

    @Mock CourseMaterialRepository materialRepository;
    @Mock CourseChapterOutlineRepository outlineRepository;
    @Mock CourseMaterialChunkingService chunkingService;
    @Mock GoldQaRepository goldQaRepository;
    @Mock PdfExtractionService pdfExtractionService;
    @Mock PdfStorageService pdfStorageService;

    ChapterOutlineService service;
    CourseChapterExcerptCache excerptCache;

    @BeforeEach
    void setUp() {
        excerptCache = new CourseChapterExcerptCache(outlineRepository);
        service = new ChapterOutlineService(
                materialRepository,
                outlineRepository,
                goldQaRepository,
                new HtmlSectionMediaService(),
                new ChapterOutlineReader(
                        materialRepository,
                        chunkingService,
                        pdfExtractionService,
                        pdfStorageService),
                excerptCache);
    }

    @Test
    void previewChapterReturnsFullBookmarkSectionWhenExpanded() throws Exception {
        String sectionBody = "Operating system section content. ".repeat(900);
        CourseChapterOutline outline = CourseChapterOutline.builder()
                .courseId("OSG203")
                .chapterKey("what-is-an-operating-system")
                .title("1.1 WHAT IS AN OPERATING SYSTEM?")
                .detectedFrom("PDF_BOOKMARK")
                .sourceMaterialIds(List.of("M1"))
                .pageStart(3)
                .pageEnd(8)
                .chunkCount(9)
                .approxChars(4500L)
                .build();
        CourseMaterial material = new CourseMaterial();
        material.setId("M1");
        material.setTitle("Modern Operating Systems 4th Edition");
        material.setPdfFileId("pdf1");
        material.setContent("1.1 WHAT IS AN OPERATING SYSTEM?\n" + sectionBody + "\nChapter 2 Next");
        material.setIndexingStatus("INDEXED");

        when(outlineRepository.findByCourseIdAndChapterKey("OSG203", "what-is-an-operating-system"))
                .thenReturn(Optional.of(outline));
        when(materialRepository.findById("M1")).thenReturn(Optional.of(material));
        when(materialRepository.countByCourseIdAndIndexingStatus("OSG203", "INDEXED")).thenReturn(1L);

        ChapterPreviewView preview = service.previewChapter("OSG203", "what-is-an-operating-system", true);

        assertTrue(preview.getExcerpt().contains("Operating system section content."));
        assertFalse(preview.getExcerpt().contains("Chapter 2 Next"));
        verify(pdfStorageService, never()).loadByFileId(anyString());
        assertTrue(outline.getMentorExcerpt().contains("Operating system section content."));
    }

    @Test
    void expandedSectionUsesIndexedSectionTextAfterCourseCacheLoads() {
        String course = "MATH";
        String key = "substitution-method";
        CourseChapterOutline outline = CourseChapterOutline.builder()
                .courseId(course).chapterKey(key).title("Substitution method")
                .detectedFrom("PDF_BOOKMARK").sourceMaterialIds(List.of("math-book"))
                .approxChars(5000L).build();
        excerptCache.replaceFromChunks(course, List.of(
                new com.ragapi.harness.model.RetrievedCourseChunk(
                        "Transform the integral using a new variable.", 1.0, "math-book", course,
                        null, null, null, "PDF", "math-book", "integration", "Integration",
                        "substitution", "Substitution method", "chunk-1", 0, "CHUNK")));
        when(outlineRepository.findByCourseIdAndChapterKey(course, key)).thenReturn(Optional.of(outline));
        when(materialRepository.countByCourseIdAndIndexingStatus(course, "INDEXED")).thenReturn(1L);

        ChapterPreviewView preview = service.previewChapter(course, key, true);

        assertTrue(preview.isHasMaterialContent());
        assertTrue(preview.getExcerpt().contains("Transform the integral"));
        assertEquals("math-book", preview.getPrimarySourceMaterialId());
        assertEquals("integration", preview.getIndexedChapterId());
        assertEquals("substitution", preview.getIndexedSectionId());
    }

    @Test
    void cachedExcerptKeepsItsOwnDocumentIdentityForCitation() {
        excerptCache.replaceFromChunks("SCI", List.of(
                new com.ragapi.harness.model.RetrievedCourseChunk(
                        "Evidence from book A.", 1.0, "book-a", "SCI", null, null, null,
                        "PDF", "book-a", "chapter-a", "Shared chapter", "section-a",
                        "Shared topic", "chunk-a", 0, "CHUNK")));
        CourseChapterOutline outline = CourseChapterOutline.builder()
                .courseId("SCI").chapterKey("shared-topic").title("Shared topic")
                .detectedFrom("PDF_BOOKMARK")
                .sourceMaterialIds(List.of("book-b", "book-a"))
                .build();
        when(outlineRepository.findByCourseIdAndChapterKey("SCI", "shared-topic"))
                .thenReturn(Optional.of(outline));

        ChapterPreviewView preview = service.previewChapter("SCI", "shared-topic", true);

        assertEquals("book-a", preview.getPrimarySourceMaterialId());
        assertEquals("Evidence from book A.", preview.getExcerpt());
    }

    @Test
    void ambiguousLegacyTitleDoesNotFallBackToAStoredMixedExcerpt() {
        excerptCache.replaceFromChunks("SCI", List.of(
                new com.ragapi.harness.model.RetrievedCourseChunk(
                        "First source.", 1.0, "book-a", "SCI", null, null, null,
                        "PDF", "book-a", "chapter-a", "Matter", "section-a",
                        "Introduction", "chunk-a", 0, "CHUNK"),
                new com.ragapi.harness.model.RetrievedCourseChunk(
                        "Second source.", 1.0, "book-b", "SCI", null, null, null,
                        "PDF", "book-b", "chapter-b", "Cells", "section-b",
                        "Introduction", "chunk-b", 0, "CHUNK")));
        CourseChapterOutline outline = CourseChapterOutline.builder()
                .courseId("SCI").chapterKey("introduction").title("Introduction")
                .sourceMaterialIds(List.of("book-a", "book-b"))
                .mentorExcerpt("First source. Second source.").build();
        when(outlineRepository.findByCourseIdAndChapterKey("SCI", "introduction"))
                .thenReturn(Optional.of(outline));

        ChapterPreviewView preview = service.previewChapter("SCI", "introduction", true);

        assertFalse(preview.isHasMaterialContent());
        assertEquals("", preview.getExcerpt());
        verify(materialRepository, never()).findById(anyString());
    }

    @Test
    void sectionMissingFromOldIndexFallsBackToStoredOutlineExcerpt() {
        excerptCache.replaceFromChunks("LANG", List.of());
        CourseChapterOutline outline = CourseChapterOutline.builder()
                .courseId("LANG").chapterKey("past-perfect").title("Past perfect")
                .detectedFrom("PDF_BOOKMARK").sourceMaterialIds(List.of("grammar-book"))
                .mentorExcerpt("An earlier past event uses the past perfect.")
                .build();
        when(outlineRepository.findByCourseIdAndChapterKey("LANG", "past-perfect"))
                .thenReturn(Optional.of(outline));
        when(materialRepository.countByCourseIdAndIndexingStatus("LANG", "INDEXED")).thenReturn(1L);

        ChapterPreviewView preview = service.previewChapter("LANG", "past-perfect", true);

        assertTrue(preview.isHasMaterialContent());
        assertTrue(preview.getExcerpt().contains("earlier past event"));
    }

    @Test
    void storedMentorExcerptDoesNotReadTheBookAgain() {
        CourseChapterOutline outline = CourseChapterOutline.builder()
                .courseId("OSG203")
                .chapterKey("what-is-an-operating-system")
                .title("1.1 WHAT IS AN OPERATING SYSTEM?")
                .detectedFrom("PDF_BOOKMARK")
                .sourceMaterialIds(List.of("M1"))
                .chunkCount(9)
                .approxChars(4500L)
                .mentorExcerpt("Stored operating system section.")
                .build();
        CourseMaterial material = new CourseMaterial();
        material.setId("M1");
        material.setTitle("Modern Operating Systems 4th Edition");
        material.setIndexingStatus("INDEXED");
        when(outlineRepository.findByCourseIdAndChapterKey("OSG203", "what-is-an-operating-system"))
                .thenReturn(Optional.of(outline));
        when(materialRepository.findOneByIdWithoutContent("M1")).thenReturn(Optional.of(material));
        when(materialRepository.countByCourseIdAndIndexingStatus("OSG203", "INDEXED")).thenReturn(1L);

        ChapterPreviewView preview = service.previewChapter("OSG203", "what-is-an-operating-system", true);

        assertEquals("Stored operating system section.", preview.getExcerpt());
        verify(materialRepository, never()).findById(anyString());
    }

    @Test
    void loadedChatUsesTheRamExcerptAndDoesNotOpenTheBook() {
        CourseChapterOutline outline = CourseChapterOutline.builder()
                .courseId("OSG203")
                .chapterKey("what-is-an-operating-system")
                .title("1.1 WHAT IS AN OPERATING SYSTEM?")
                .detectedFrom("PDF_BOOKMARK")
                .sourceMaterialIds(List.of("M1"))
                .mentorExcerpt("Stored operating system section.")
                .build();
        CourseMaterial material = new CourseMaterial();
        material.setId("M1");
        material.setTitle("Modern Operating Systems 4th Edition");
        material.setIndexingStatus("INDEXED");
        when(outlineRepository.findByCourseIdOrderByTitleAsc("OSG203")).thenReturn(List.of(outline));
        when(outlineRepository.findByCourseIdAndChapterKey("OSG203", "what-is-an-operating-system"))
                .thenReturn(Optional.of(outline));
        when(materialRepository.findOneByIdWithoutContent("M1")).thenReturn(Optional.of(material));
        when(materialRepository.countByCourseIdAndIndexingStatus("OSG203", "INDEXED")).thenReturn(1L);

        excerptCache.loadCourse("OSG203");
        ChapterPreviewView preview = service.previewChapter("OSG203", "what-is-an-operating-system", true);

        assertEquals("Stored operating system section.", preview.getExcerpt());
        assertTrue(preview.isHasMaterialContent());
        verify(materialRepository, never()).findById(anyString());
    }

    @Test
    void loadedChatLeavesAChapterWithoutAnExcerptEmpty() {
        CourseChapterOutline outline = CourseChapterOutline.builder()
                .courseId("OSG203")
                .chapterKey("empty-chapter")
                .title("Empty chapter")
                .detectedFrom("PDF_BOOKMARK")
                .sourceMaterialIds(List.of("M1"))
                .build();
        when(outlineRepository.findByCourseIdOrderByTitleAsc("OSG203")).thenReturn(List.of(outline));
        when(outlineRepository.findByCourseIdAndChapterKey("OSG203", "empty-chapter"))
                .thenReturn(Optional.of(outline));
        when(materialRepository.countByCourseIdAndIndexingStatus("OSG203", "INDEXED")).thenReturn(1L);

        excerptCache.loadCourse("OSG203");
        ChapterPreviewView preview = service.previewChapter("OSG203", "empty-chapter", true);

        assertEquals("", preview.getExcerpt());
        assertFalse(preview.isHasMaterialContent());
        verify(materialRepository, never()).findById(anyString());
        verify(outlineRepository, never()).save(any());
    }

    @Test
    void ignoreChapterHidesOutlineFromSuggestedList() {
        CourseChapterOutline outline = CourseChapterOutline.builder()
                .id("O1")
                .courseId("PRJ301")
                .chapterKey("jspx-note")
                .title("A Note about JSP Documents (JSPX)")
                .status("SUGGESTED")
                .build();
        when(outlineRepository.findByCourseIdAndChapterKey("PRJ301", "jspx-note"))
                .thenReturn(Optional.of(outline));
        when(outlineRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(goldQaRepository.findByCourseIdOrderByCreatedAtDesc("PRJ301")).thenReturn(List.of());
        when(materialRepository.countByCourseIdAndIndexingStatus("PRJ301", "INDEXED")).thenReturn(1L);

        var hidden = service.ignoreChapter("PRJ301", "jspx-note");

        assertEquals("IGNORED", outline.getStatus());
        assertEquals("IGNORED", hidden.getStatus());
    }

    @Test
    void refreshOutlinesUsesPdfBookmarksWhenAvailable() {
        String filler = "Computer science fundamentals and architecture. ".repeat(120);
        CourseMaterial material = new CourseMaterial();
        material.setId("M1");
        material.setCourseId("CS101");
        material.setTitle("Foundations of Computer Science");
        material.setIndexingStatus("INDEXED");
        material.setPageCount(300);
        material.setContent(filler);
        material.setTableOfContents(List.of(
                MaterialTocEntry.builder().title("Chapter 1: Introduction").level(0).pageStart(10).pageEnd(39).build(),
                MaterialTocEntry.builder().title("1.1 Turing Model").level(1).pageStart(12).pageEnd(39).build(),
                MaterialTocEntry.builder().title("Chapter 2: Number Systems").level(0).pageStart(40).pageEnd(300).build()
        ));

        when(materialRepository.findByCourseId("CS101")).thenReturn(List.of(material));
        when(chunkingService.chunk(anyString())).thenAnswer(inv -> {
            String text = inv.getArgument(0);
            int parts = Math.max(1, text.length() / 500);
            return java.util.stream.IntStream.range(0, parts).mapToObj(i -> "chunk-" + i).toList();
        });
        when(outlineRepository.findByCourseIdAndChapterKey(eq("CS101"), anyString()))
                .thenReturn(Optional.empty());
        when(outlineRepository.findByCourseIdOrderByTitleAsc("CS101")).thenReturn(List.of());
        when(outlineRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.refreshOutlinesForCourse("CS101");

        ArgumentCaptor<CourseChapterOutline> saved = ArgumentCaptor.forClass(CourseChapterOutline.class);
        verify(outlineRepository, times(3)).save(saved.capture());
        assertTrue(saved.getAllValues().stream().anyMatch(o ->
                "Chapter 1: Introduction".equals(o.getTitle())
                        && "PDF_BOOKMARK".equals(o.getDetectedFrom())
                        && o.getPageStart() == 10));
        assertTrue(saved.getAllValues().stream().anyMatch(o ->
                "1.1 Turing Model".equals(o.getTitle()) && o.getTocLevel() == 1));
    }

    @Test
    void refreshOutlinesFallsBackToMaterialTitleWithoutBookmarks() {
        String filler = "Servlet is a Java web component with request and response lifecycle. ".repeat(80);
        CourseMaterial material = new CourseMaterial();
        material.setId("M1");
        material.setCourseId("PRJ301");
        material.setTitle("Web Programming");
        material.setIndexingStatus("INDEXED");
        material.setContent(filler);
        when(materialRepository.findByCourseId("PRJ301")).thenReturn(List.of(material));
        when(chunkingService.chunk(anyString())).thenAnswer(inv -> {
            String text = inv.getArgument(0);
            int parts = Math.max(1, text.length() / 500);
            return java.util.stream.IntStream.range(0, parts).mapToObj(i -> "chunk-" + i).toList();
        });
        when(outlineRepository.findByCourseIdAndChapterKey(eq("PRJ301"), anyString()))
                .thenReturn(Optional.empty());
        when(outlineRepository.findByCourseIdOrderByTitleAsc("PRJ301")).thenReturn(List.of());
        when(outlineRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.refreshOutlinesForCourse("PRJ301");

        ArgumentCaptor<CourseChapterOutline> saved = ArgumentCaptor.forClass(CourseChapterOutline.class);
        verify(outlineRepository, times(1)).save(saved.capture());
        CourseChapterOutline outline = saved.getValue();
        assertEquals("Web Programming", outline.getTitle());
        assertEquals("MATERIAL_TITLE", outline.getDetectedFrom());
    }

    @Test
    void extractSectionByTitleReturnsSectionBody() {
        String content = """
                Chapter 1: Introduction
                Intro text here.

                1.1 Turing Model
                Turing details here.

                Chapter 2: Number Systems
                Numbers here.
                """;
        String section = ChapterOutlineService.extractSectionByTitle(content, "1.1 Turing Model");
        assertTrue(section.contains("Turing details"));
        assertFalse(section.contains("Chapter 2"));
    }

    @Test
    void parentSectionKeepsChildSubsectionsUntilTheNextSibling() {
        String content = """
                1.2 Objects in Python
                Python objects are values.

                1.2.1 Identifiers
                An identifier names an object.

                1.2.2 Values and types
                Every object has a type.

                1.3 Next topic
                This is a different section.
                """;

        String parent = ChapterOutlineService.extractSectionByTitle(content, "1.2 Objects in Python");
        String child = ChapterOutlineService.extractSectionByTitle(content, "1.2.1 Identifiers");

        assertTrue(parent.contains("An identifier names an object"));
        assertTrue(parent.contains("Every object has a type"));
        assertFalse(parent.contains("different section"));
        assertTrue(child.contains("An identifier names an object"));
        assertFalse(child.contains("Every object has a type"));
    }

    @Test
    void extractSectionByTitleSkipsPrefaceAndContentsForTheChapterBody() {
        String content = """
                The later chapters cover object-oriented programming, using web services.
                1.1 Early topic
                Early details.

                14 Object-oriented programming 167

                Chapter 14
                Object-oriented
                programming
                14.1 Managing larger programs
                A program can be split into objects.
                class PartyAnimal:
                    x = 0
                168 CHAPTER 14. OBJECT-ORIENTED PROGRAMMING
                14.2 Getting started
                Objects bundle code and data.

                Chapter 15
                Databases
                SQL here.
                """;
        String section = ChapterOutlineService.extractSectionByTitle(content, "Object-oriented programming");
        assertTrue(section.contains("class PartyAnimal"));
        assertTrue(section.contains("Objects bundle code and data"));
        assertFalse(section.contains("The later chapters"));
        assertFalse(section.contains("SQL here"));
    }

    @Test
    void confirmChaptersMarksSelectedAsConfirmed() {
        CourseChapterOutline a = CourseChapterOutline.builder()
                .id("O1").courseId("PRJ301").chapterKey("jsp").title("JSP").status("SUGGESTED").build();
        CourseChapterOutline b = CourseChapterOutline.builder()
                .id("O2").courseId("PRJ301").chapterKey("servlet").title("Servlet").status("CONFIRMED").build();
        when(materialRepository.findByCourseId("PRJ301")).thenReturn(List.of());
        when(outlineRepository.findByCourseIdOrderByTitleAsc("PRJ301")).thenReturn(List.of(a, b));
        when(outlineRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(outlineRepository.findByCourseIdAndStatusOrderByTitleAsc("PRJ301", "CONFIRMED"))
                .thenReturn(List.of(a));
        when(goldQaRepository.findByCourseIdOrderByCreatedAtDesc("PRJ301")).thenReturn(List.of());
        when(materialRepository.countByCourseIdAndIndexingStatus("PRJ301", "INDEXED")).thenReturn(0L);

        ConfirmChaptersRequest request = new ConfirmChaptersRequest();
        request.setCourseId("PRJ301");
        request.setChapterKeys(List.of("jsp"));
        request.setConfirmedBy("S1");

        var confirmed = service.confirmChapters(request);

        assertEquals(1, confirmed.size());
        assertEquals("CONFIRMED", a.getStatus());
        assertEquals("SUGGESTED", b.getStatus());
    }

    @Test
    void refreshOutlinesIgnoresLegacyHeadingOutlines() {
        String filler = "Processes, threads, scheduling and synchronization in operating systems. ".repeat(40);
        CourseMaterial material = new CourseMaterial();
        material.setId("M-OSG");
        material.setCourseId("OSG203");
        material.setTitle("Modern Operating Systems 4th Edition");
        material.setIndexingStatus("INDEXED");
        material.setContent(filler);
        CourseChapterOutline legacyHeading = CourseChapterOutline.builder()
                .id("OLD1")
                .courseId("OSG203")
                .chapterKey("process-management")
                .title("Process Management")
                .status("SUGGESTED")
                .detectedFrom("HEADING")
                .build();
        when(materialRepository.findByCourseId("OSG203")).thenReturn(List.of(material));
        when(chunkingService.chunk(anyString())).thenAnswer(inv -> {
            String text = inv.getArgument(0);
            int parts = Math.max(1, text.length() / 500);
            return java.util.stream.IntStream.range(0, parts).mapToObj(i -> "chunk-" + i).toList();
        });
        when(outlineRepository.findByCourseIdAndChapterKey(eq("OSG203"), anyString()))
                .thenReturn(Optional.empty());
        when(outlineRepository.findByCourseIdOrderByTitleAsc("OSG203")).thenReturn(List.of(legacyHeading));
        when(outlineRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.refreshOutlinesForCourse("OSG203");

        assertEquals("IGNORED", legacyHeading.getStatus());
    }

    @Test
    void chaptersIgnoredDuringAReindexComeBackButMentorIgnoresStay() {
        String body = "Loops and functions in Python explained with many examples. ".repeat(60);
        CourseMaterial material = new CourseMaterial();
        material.setId("M-PY");
        material.setCourseId("PFP191");
        material.setTitle("Main Material");
        material.setIndexingStatus("INDEXED");
        material.setContent("Chapter 1. Why should you learn to write programs\n" + body
                + "\nChapter 2. Variables, expressions, and statements\n" + body);
        CourseChapterOutline autoIgnored = CourseChapterOutline.builder()
                .id("O1").courseId("PFP191")
                .chapterKey(com.ragapi.harness.util.ChapterKeyUtils.toChapterKey("Chapter 1. Why should you learn to write programs"))
                .title("Chapter 1. Why should you learn to write programs")
                .status("IGNORED").detectedFrom("TEXT_HEADING").build();
        CourseChapterOutline mentorIgnored = CourseChapterOutline.builder()
                .id("O2").courseId("PFP191")
                .chapterKey(com.ragapi.harness.util.ChapterKeyUtils.toChapterKey("Chapter 2. Variables, expressions, and statements"))
                .title("Chapter 2. Variables, expressions, and statements")
                .status("IGNORED").ignoredBy("MENTOR").detectedFrom("TEXT_HEADING").build();
        when(materialRepository.findByCourseId("PFP191")).thenReturn(List.of(material));
        when(chunkingService.chunk(anyString())).thenReturn(List.of("chunk"));
        when(outlineRepository.findByCourseIdAndChapterKey("PFP191", autoIgnored.getChapterKey()))
                .thenReturn(Optional.of(autoIgnored));
        when(outlineRepository.findByCourseIdAndChapterKey("PFP191", mentorIgnored.getChapterKey()))
                .thenReturn(Optional.of(mentorIgnored));
        when(outlineRepository.findByCourseIdOrderByTitleAsc("PFP191")).thenReturn(List.of(autoIgnored, mentorIgnored));
        when(outlineRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.refreshOutlinesForCourse("PFP191");

        assertEquals("SUGGESTED", autoIgnored.getStatus());
        assertEquals("IGNORED", mentorIgnored.getStatus());
    }

    @Test
    void refreshOutlinesSplitsHtmlWebsiteSectionsIntoChapters() {
        String content = """
                Source URL: https://docs.example.com/pro/intro
                Page title: Introduction to PRO

                PRO intro body with enough text for indexing and training coverage.

                ---

                Source URL: https://docs.example.com/pro/ch1.html#sec-1.2
                Page title: Chapter 1. Introduction

                Loops and arrays body with enough text for indexing and training coverage.
                """;
        CourseMaterial material = new CourseMaterial();
        material.setId("M-HTML");
        material.setCourseId("PRO192");
        material.setTitle("PRF192");
        material.setSourceType("HTML_URL");
        material.setIndexingStatus("INDEXED");
        material.setImportedPageCount(2);
        material.setContent(content);

        when(materialRepository.findByCourseId("PRO192")).thenReturn(List.of(material));
        when(chunkingService.chunk(anyString())).thenAnswer(inv -> {
            String text = inv.getArgument(0);
            int parts = Math.max(1, text.length() / 40);
            return java.util.stream.IntStream.range(0, parts).mapToObj(i -> "chunk-" + i).toList();
        });
        when(outlineRepository.findByCourseIdAndChapterKey(eq("PRO192"), anyString()))
                .thenReturn(Optional.empty());
        when(outlineRepository.findByCourseIdOrderByTitleAsc("PRO192")).thenReturn(List.of());
        when(outlineRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.refreshOutlinesForCourse("PRO192");

        ArgumentCaptor<CourseChapterOutline> saved = ArgumentCaptor.forClass(CourseChapterOutline.class);
        verify(outlineRepository, atLeast(2)).save(saved.capture());
        assertTrue(saved.getAllValues().stream().anyMatch(o ->
                "Introduction to PRO".equals(o.getTitle())
                        && "HTML_SECTION".equals(o.getDetectedFrom())
                        && o.getChunkCount() > 0
                        && o.getPageStart() == null));
        assertTrue(saved.getAllValues().stream().anyMatch(o ->
                o.getTitle().startsWith("1.2")
                        && o.getTitle().contains("Chapter 1. Introduction")
                        && "HTML_SECTION".equals(o.getDetectedFrom())));
    }

    @Test
    void resolveHtmlSectionTitleUsesUrlFragmentWhenPageTitleRepeats() {
        assertEquals(
                "1.2 · Chapter 1. Introduction",
                ChapterOutlineService.resolveHtmlSectionTitle(
                        "Chapter 1. Introduction",
                        "https://docs.example.com/ch1.html#jvms-1.2",
                        1
                )
        );
        assertEquals(
                "Preface to the Java SE 8 Edition",
                ChapterOutlineService.resolveHtmlSectionTitle(
                        "Preface to the Java SE 8 Edition",
                        "https://docs.example.com/preface.html",
                        1
                )
        );
    }

    @Test
    void extractHtmlSectionByTitleReturnsSelectedWebsitePage() {
        String content = """
                Source URL: https://docs.example.com/a
                Page title: Alpha Topic

                Alpha body.

                ---

                Source URL: https://docs.example.com/b
                Page title: Beta Topic

                Beta body.
                """;
        String section = ChapterOutlineService.extractHtmlSectionByTitle(content, "Beta Topic");
        assertTrue(section.contains("Beta body."));
        assertFalse(section.contains("Alpha body."));
    }

    @Test
    void suggestChaptersReadsPersistedOutlinesWithoutRebuilding() {
        CourseChapterOutline outline = CourseChapterOutline.builder()
                .id("O1")
                .courseId("PRJ301")
                .chapterKey("jsp")
                .title("JSP")
                .status("SUGGESTED")
                .chunkCount(4)
                .approxChars(2000L)
                .build();
        when(outlineRepository.findByCourseIdOrderByTitleAsc("PRJ301")).thenReturn(List.of(outline));
        when(goldQaRepository.findByCourseIdOrderByCreatedAtDesc("PRJ301")).thenReturn(List.of());
        when(materialRepository.countByCourseIdAndIndexingStatus("PRJ301", "INDEXED")).thenReturn(1L);

        var chapters = service.suggestChapters("PRJ301");

        assertEquals(1, chapters.size());
        assertEquals("JSP", chapters.get(0).getTitle());
        verify(chunkingService, never()).chunk(anyString());
        verify(outlineRepository, never()).save(any());
    }
    @Test
    void suggestChaptersDoesNotRebuildPersistedHtmlOutlineDuringChat() {
        String content = """
                Source URL: https://docs.example.com/pro/intro
                Page title: Introduction to PRO

                Intro section content.

                ---

                Source URL: https://docs.example.com/pro/chapter
                Page title: Chapter 1

                Chapter section content.
                """;
        CourseMaterial material = new CourseMaterial();
        material.setId("M-HTML");
        material.setCourseId("PRO192");
        material.setTitle("PRO docs");
        material.setSourceType("HTML_URL");
        material.setIndexingStatus("INDEXED");
        material.setImportedPageCount(12);
        material.setContent(content);

        CourseChapterOutline outline = CourseChapterOutline.builder()
                .id("O-HTML")
                .courseId("PRO192")
                .chapterKey("introduction-to-pro")
                .title("Introduction to PRO")
                .status("SUGGESTED")
                .detectedFrom("HTML_SECTION")
                .sourceMaterialIds(List.of("M-HTML"))
                .chunkCount(4)
                .approxChars(2000L)
                .build();

        when(outlineRepository.findByCourseIdOrderByTitleAsc("PRO192")).thenReturn(List.of(outline));
        when(goldQaRepository.findByCourseIdOrderByCreatedAtDesc("PRO192")).thenReturn(List.of());
        when(materialRepository.countByCourseIdAndIndexingStatus("PRO192", "INDEXED")).thenReturn(1L);
        // This fixture would trigger the old HTML under-splitting rebuild heuristic.
        lenient().when(materialRepository.findByCourseId("PRO192")).thenReturn(List.of(material));

        var chapters = service.suggestChapters("PRO192");

        assertEquals(1, chapters.size());
        assertEquals("Introduction to PRO", chapters.get(0).getTitle());
        verify(materialRepository, never()).findByCourseId("PRO192");
        verify(chunkingService, never()).chunk(anyString());
        verify(outlineRepository, never()).save(any());
    }

}
