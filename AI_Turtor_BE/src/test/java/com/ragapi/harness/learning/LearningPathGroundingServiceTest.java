package com.ragapi.harness.learning;
import com.ragapi.harness.curriculum.ChapterOutlineService;
import com.ragapi.harness.curriculum.CourseCurriculumOverviewService;
import com.ragapi.harness.util.StudyLessonTitles;

import com.ragapi.dto.SuggestionItem;
import com.ragapi.dto.RagSourceEvidence;
import com.ragapi.dto.cotraining.ChapterOutlineView;
import com.ragapi.infrastructure.elasticsearch.ElasticsearchCourseSearchAdapter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LearningPathGroundingServiceTest {

    @Mock ChapterOutlineService chapterOutlineService;
    @Mock ElasticsearchCourseSearchAdapter courseSearchAdapter;
    @Mock CourseCurriculumOverviewService curriculumOverviewService;
    @InjectMocks LearningPathGroundingService service;

    @Test
    void broadTopicKeepsTheSameNumberedLessonsAsTheWelcomeCatalog() {
        when(curriculumOverviewService.materialLessonChipsForRetrieval("PRJ301")).thenReturn(List.of(
                new StudyLessonTitles.Chip("Bài 1: Java Enterprise", "Java Platform, Enterprise Edition"),
                new StudyLessonTitles.Chip("Bài 2: Web Container", "Web Containers"),
                new StudyLessonTitles.Chip("Bài 3: Servlet đầu tiên", "Writing First Servlet"),
                new StudyLessonTitles.Chip("Bài 4: JSP", "JavaServer Pages"),
                new StudyLessonTitles.Chip("Bài 5: Sessions", "Sessions")
        ));
        when(chapterOutlineService.suggestChapters("PRJ301")).thenReturn(List.of(
                chapter("java", "Java Platform, Enterprise Edition", 1, "main"),
                chapter("web", "Web Containers", 20, "main"),
                chapter("servlet", "Writing First Servlet", 40, "main"),
                chapter("jsp", "JavaServer Pages", 60, "main"),
                chapter("sessions", "Sessions", 80, "main"),
                chapter("controllers", "Replacing Your Servlets with Controllers", 200, "other"),
                chapter("spring", "Configuring RESTful Web Services with Spring MVC", 240, "other")
        ));

        List<SuggestionItem> result = service.ground("PRJ301", "Kiến trúc", List.of(), List.of(), "STANDARD", false);
        assertThat(result).extracting(SuggestionItem::getChapterTitle).containsExactly(
                "Java Platform, Enterprise Edition", "Web Containers", "Writing First Servlet",
                "JavaServer Pages", "Sessions");
        assertThat(service.pathAnswer(result)).contains("5. Bài 5: Sessions")
                .doesNotContain("Configuring RESTful Web Services with Spring MVC");
        assertThat(service.canonicalLesson("PRJ301", 5)).get()
                .extracting(SuggestionItem::getChapterTitle).isEqualTo("Sessions");
    }

    @Test
    void databaseCourseKeepsItsOwnLessonNumbersWhenFocusingOnALaterChapter() {
        when(curriculumOverviewService.materialLessonChipsForRetrieval("DBI202")).thenReturn(List.of(
                new StudyLessonTitles.Chip("Bài 1: Giới thiệu cơ sở dữ liệu", "Introduction to Databases"),
                new StudyLessonTitles.Chip("Bài 2: Mô hình quan hệ", "Relational Model"),
                new StudyLessonTitles.Chip("Bài 3: Chuẩn hóa (Normalization)", "Database Normalization"),
                new StudyLessonTitles.Chip("Bài 4: Truy vấn SQL", "SQL Queries")
        ));
        when(chapterOutlineService.suggestChapters("DBI202")).thenReturn(List.of(
                chapter("intro", "Introduction to Databases", 1, "database-book"),
                chapter("relational", "Relational Model", 20, "database-book"),
                chapter("normalization", "Database Normalization", 40, "database-book"),
                chapter("sql", "SQL Queries", 60, "database-book")
        ));

        List<SuggestionItem> result = service.ground(
                "DBI202", "Tôi muốn học Normalization", List.of(), List.of(), "STANDARD", false);
        assertThat(result).extracting(SuggestionItem::getChapterTitle)
                .containsExactly("Database Normalization", "SQL Queries");
        assertThat(service.pathAnswer(result)).contains("3. Bài 3: Chuẩn hóa (Normalization)")
                .doesNotContain("1. Bài 3:");
        assertThat(service.canonicalLesson("DBI202", 2)).get()
                .extracting(SuggestionItem::getChapterTitle).isEqualTo("Relational Model");
    }

    @Test
    void dataStructuresSubsectionDoesNotBecomeAFakeNumberedLesson() {
        when(curriculumOverviewService.materialLessonChipsForRetrieval("CSD201")).thenReturn(List.of(
                new StudyLessonTitles.Chip("Bài 1: Cấu trúc dữ liệu cơ bản", "Fundamental Data Structures"),
                new StudyLessonTitles.Chip("Bài 2: Cây", "Trees")
        ));
        when(chapterOutlineService.suggestChapters("CSD201")).thenReturn(List.of(
                chapter("fundamental", "Fundamental Data Structures", 1, "structures-book"),
                chapter("linked", "Singly Linked Lists", 12, "structures-book"),
                chapter("trees", "Trees", 70, "structures-book")
        ));

        List<SuggestionItem> result = service.ground(
                "CSD201", "Singly Linked Lists", List.of(), List.of(), "STANDARD", false);
        assertThat(result).extracting(SuggestionItem::getChapterTitle).containsExactly("Singly Linked Lists");
        assertThat(result.get(0).getTitle()).startsWith("Học mục:").doesNotContain("Bài 1:");
        assertThat(service.canonicalLesson("CSD201", 1)).get()
                .extracting(SuggestionItem::getChapterTitle).isEqualTo("Fundamental Data Structures");
    }

    @Test
    void mathematicsCatalogUsesTheSameGenericChapterSelection() {
        when(curriculumOverviewService.materialLessonChipsForRetrieval("MAT101")).thenReturn(List.of(
                new StudyLessonTitles.Chip("Bài 1: Phương trình tuyến tính", "Linear Equations"),
                new StudyLessonTitles.Chip("Bài 2: Đạo hàm", "Derivatives"),
                new StudyLessonTitles.Chip("Bài 3: Tích phân", "Integrals")
        ));
        when(chapterOutlineService.suggestChapters("MAT101")).thenReturn(List.of(
                chapter("linear", "Linear Equations", 1, "math-book"),
                chapter("derivatives", "Derivatives", 30, "math-book"),
                chapter("integrals", "Integrals", 60, "math-book")
        ));

        List<SuggestionItem> result = service.ground("MAT101", "Derivatives", List.of(), List.of(), "STANDARD", false);
        assertThat(result).extracting(SuggestionItem::getChapterTitle)
                .containsExactly("Derivatives", "Integrals");
        assertThat(service.pathAnswer(result)).contains("2. Bài 2: Đạo hàm");
        assertThat(service.canonicalLesson("MAT101", 2)).get()
                .extracting(SuggestionItem::getChapterKey).isEqualTo("derivatives");
    }

    @Test
    void exposesOnlyMaterialBackedHeadingsWithPerLessonIdentity() {
        when(chapterOutlineService.suggestChapters("PFP191")).thenReturn(List.of(
                chapter("debug-list", "Debugging Lists", 20, "material-main"),
                chapter("debug-dict", "Debugging Dictionaries", 30, "material-main"),
                ChapterOutlineView.builder()
                        .chapterKey("copyright")
                        .title("Copyright Detail")
                        .materialHealth("NO_MATERIAL")
                        .pageStart(14)
                        .build()
        ));

        List<SuggestionItem> result = service.ground(
                "PFP191",
                "Hôm nay mình muốn học Debugging",
                List.of(
                        new SuggestionItem("Bắt đầu bài 1: Debugging danh sách", "", List.of(), "AI"),
                        new SuggestionItem("Bắt đầu bài 2: Debugging từ điển", "", List.of(), "AI")
                )
        );

        assertThat(result).extracting(SuggestionItem::getChapterKey)
                .containsExactly("debug-list", "debug-dict");
        assertThat(result).extracting(SuggestionItem::getChapterTitle)
                .containsExactly("Debugging Lists", "Debugging Dictionaries");
        assertThat(result).allSatisfy(item -> {
            assertThat(item.getSourceMaterialIds()).containsExactly("material-main");
            assertThat(item.getSourceChunkIds()).isEmpty();
            assertThat(item.getSource()).isEqualTo("MATERIAL_OUTLINE");
        });
    }

    @Test
    void topiclessStudyStartOffersTheFirstCourseLessons() {
        when(chapterOutlineService.suggestChapters("PFP191")).thenReturn(List.of(
                chapter("preface", "Preface", 1, "material-main"),
                chapter("variables", "Variables, expressions, and statements", 12, "material-main"),
                chapter("objects", "Object-oriented programming", 167, "material-main")
        ));

        List<SuggestionItem> result = service.ground("PFP191", "Hôm nay mình muốn học", List.of(), List.of(), null, true);

        assertThat(result).extracting(SuggestionItem::getChapterTitle)
                .containsExactly("Variables, expressions, and statements", "Object-oriented programming");
        assertThat(result.get(0).getTitle()).startsWith("Bắt đầu bài 1:");
        assertThat(service.guidanceAnswer("PFP191"))
                .contains("chưa soạn bài học")
                .contains("Bắt đầu bài 1: Variables, expressions, and statements");
    }

    @Test
    void returnsNoClickableLessonWhenNoRelevantMaterialHeadingExists() {
        when(chapterOutlineService.suggestChapters("PFP191")).thenReturn(List.of(
                chapter("servlet", "Servlet Lifecycle", 10, "material-main")
        ));

        assertThat(service.ground(
                "PFP191",
                "Debugging dictionaries",
                List.of(new SuggestionItem("Bài 1: Dictionary", "", List.of(), "AI"))
        )).isEmpty();
    }

    @Test
    void vietnameseStudyTopicUsesVerifiedEnglishRetrievalEvidence() {
        when(chapterOutlineService.suggestChapters("DBI202")).thenReturn(List.of(
                chapter("intro", "Introduction to Database Systems", 10, "db-textbook"),
                chapter("normalization", "Relational Database Design and Normalization", 120, "db-textbook")
        ));
        RagSourceEvidence evidence = RagSourceEvidence.builder()
                .materialId("db-textbook")
                .chunkId("chunk-intro")
                .chapter("Introduction to Database Systems")
                .excerpt("A database is a shared collection of logically related data and its description.")
                .sourceKind("COURSE_MATERIAL")
                .excerptVerified(true)
                .build();

        List<SuggestionItem> result = service.ground(
                "DBI202",
                "Tôi muốn học về cơ sở dữ liệu",
                List.of(),
                List.of(evidence)
        );

        assertThat(result).isNotEmpty();
        assertThat(result.get(0).getChapterTitle()).isEqualTo("Introduction to Database Systems");
        assertThat(result.get(0).getSourceMaterialIds()).containsExactly("db-textbook");
    }

    @Test
    void verifiedEvidenceIsSafeFallbackWhenOutlineHasOnlyWholeBook() {
        when(chapterOutlineService.suggestChapters("DBI202")).thenReturn(List.of(
                chapter("main", "Main Material", 1, "db-textbook")
        ));
        RagSourceEvidence evidence = RagSourceEvidence.builder()
                .materialId("db-textbook")
                .chunkId("chunk-sql")
                .chapter("SQL Data Definition")
                .excerpt("SQL data definition includes statements that create and alter database schemas.")
                .sourceKind("COURSE_MATERIAL")
                .excerptVerified(true)
                .build();

        List<SuggestionItem> result = service.ground(
                "DBI202",
                "Tôi muốn học về cơ sở dữ liệu SQL",
                List.of(),
                List.of(evidence)
        );

        assertThat(result).extracting(SuggestionItem::getChapterTitle)
                .containsExactly("SQL Data Definition");
        assertThat(result.get(0).getSourceChunkIds()).containsExactly("chunk-sql");
        assertThat(result.get(0).getSource()).isEqualTo("RETRIEVED_EVIDENCE");
    }

    @Test
    void internalReviewNotesAreNotNumberedAsCourseLessons() {
        when(chapterOutlineService.suggestChapters("PRF192")).thenReturn(List.of(
                chapter("files", "Files", 90, "textbook"),
                chapter("review-note", "Senior-approved knowledge: Pointers and operator precedence", 1, "note"),
                chapter("pointers", "Pointers", 40, "textbook")
        ));

        List<SuggestionItem> result = service.ground(
                "PRF192",
                "Hôm nay tôi muốn học Pointers",
                List.of(new SuggestionItem("Bắt đầu bài 1: Files", "", List.of(), "AI"))
        );

        assertThat(result).extracting(SuggestionItem::getChapterTitle).containsExactly("Pointers");
        assertThat(result.get(0).getTitle()).doesNotContain("Senior-approved");
        assertThat(service.pathAnswer(result)).contains("Pointers").doesNotContain("Senior-approved");
    }

    @Test
    void studyStartUsesIndexedChapterHeadingsWhenTheOutlineIsOnlyTheWholeBook() {
        when(chapterOutlineService.suggestChapters("PRF192")).thenReturn(List.of(
                chapter("main", "Main Material", 1, "textbook"),
                chapter("note", "Senior-approved knowledge: Pointers and operator precedence", 1, "note")
        ));
        when(courseSearchAdapter.listChapterTitles("PRF192")).thenReturn(List.of(
                "Chapter 8 - Files Page 100",
                "Document",
                "Chapter 1. Introduction",
                "Chapter 2 - Basic Computations Page 11",
                "Senior-approved knowledge: Pointers"
        ));

        List<SuggestionItem> result = service.ground(
                "PRF192",
                "Hôm nay tôi muốn học cú pháp ngôn ngữ C",
                List.of()
        );

        assertThat(result).extracting(SuggestionItem::getChapterTitle)
                .containsExactly(
                        "Chapter 1. Introduction",
                        "Chapter 2. Basic Computations",
                        "Chapter 8. Files"
                );
        assertThat(result.get(0).getSourceMaterialIds()).containsExactly("textbook");
        assertThat(service.pathAnswer(result)).contains("Chapter 1. Introduction").doesNotContain("Senior-approved");
    }

    @Test
    void supportLevelKeepsOnlyRealChaptersAndChangesHowManyLessonsAppear() {
        when(chapterOutlineService.suggestChapters("PFP191")).thenReturn(List.of(
                chapter("c1", "Counting and summing loops", 10, "textbook"),
                chapter("c2", "Nested loops", 20, "textbook"),
                chapter("c3", "Loop patterns", 30, "textbook"),
                chapter("c4", "Iteration loops", 40, "textbook"),
                chapter("c5", "While loops", 50, "textbook"),
                chapter("c6", "Files and loops", 60, "textbook"),
                chapter("other", "Dictionaries", 70, "textbook")
        ));
        List<SuggestionItem> proposed = List.of(
                new SuggestionItem("Bài 1: Invented topic", "", List.of(), "AI")
        );

        List<SuggestionItem> high = service.ground(
                "PFP191", "Hôm nay mình muốn học loops", proposed, List.of(), "HIGH_SUPPORT");
        List<SuggestionItem> standard = service.ground(
                "PFP191", "Hôm nay mình muốn học loops", proposed, List.of(), "STANDARD");
        List<SuggestionItem> challenge = service.ground(
                "PFP191", "Hôm nay mình muốn học loops", proposed, List.of(), "CHALLENGE");

        assertThat(high).extracting(SuggestionItem::getChapterTitle)
                .containsExactly(
                        "Counting and summing loops",
                        "Nested loops",
                        "Loop patterns",
                        "Iteration loops",
                        "While loops",
                        "Files and loops"
                );
        assertThat(standard).hasSize(5);
        assertThat(challenge).extracting(SuggestionItem::getChapterTitle)
                .containsExactly("Counting and summing loops", "Nested loops", "Loop patterns");
        assertThat(high).extracting(SuggestionItem::getChapterTitle).doesNotContain("Dictionaries", "Invented topic");
        assertThat(service.pathAnswer(high, "HIGH_SUPPORT")).contains("chia nhỏ");
        assertThat(service.pathAnswer(challenge, "CHALLENGE")).contains("ít bài hơn");
    }

    @Test
    void bookPartDividersAreNotTaughtAsLessons() {
        when(chapterOutlineService.suggestChapters("PRJ301")).thenReturn(List.of(
                chapter("part-roman", "Part III: Persisting Data with JPA and Hibernate ORM", 540, "book"),
                chapter("part-digit", "Part 3: Persisting Data with JPA and Hibernate ORM", 541, "book"),
                chapter("jpa", "Chapter 19: Introducing Java Persistence API and Hibernate ORM", 560, "book"),
                chapter("mapping", "Chapter 20: Mapping Entities to Tables with JPA Annotations", 580, "book")
        ));

        List<SuggestionItem> result = service.ground(
                "PRJ301",
                "Hôm nay mình muốn học Hibernate",
                List.of(),
                List.of(),
                "CHALLENGE"
        );

        assertThat(result).extracting(SuggestionItem::getChapterTitle)
                .containsExactly("Chapter 19: Introducing Java Persistence API and Hibernate ORM");
        assertThat(result).extracting(SuggestionItem::getTitle)
                .containsExactly("Bắt đầu bài 1: Java Persistence API and Hibernate ORM");
        assertThat(service.pathAnswer(result))
                .contains("Mục trong tài liệu: Chapter 19: Introducing Java Persistence API and Hibernate ORM");
    }

    @Test
    void jdbcQuestionKeepsTheDatabaseChaptersAndSkipsUnrelatedOnes() {
        when(chapterOutlineService.suggestChapters("PRJ301")).thenReturn(List.of(
                chapter("intro", "Chapter 1: Introducing Java Platform, Enterprise Edition", 20, "book"),
                chapter("validator", "Chapter 16: Using JSR 349, Spring Framework, and Hibernate Validator for Bean Validation", 500, "book"),
                chapter("jdbc", "Chapter 12: JDBC Database Access", 240, "book"),
                chapter("jpa", "Chapter 19: Introducing Java Persistence API and Hibernate ORM", 560, "book"),
                chapter("mapping", "Chapter 20: Mapping Entities to Tables with JPA Annotations", 580, "book"),
                chapter("repo", "Chapter 21: Using JPA in Spring Framework Repositories", 600, "book")
        ));
        RagSourceEvidence summary = RagSourceEvidence.builder()
                .materialId("book")
                .chunkId("chunk-summary")
                .chapter("Summary")
                .pageStart(601)
                .excerpt("This summary reviews the Java Persistence API, Hibernate ORM, JPA annotations, and Spring repositories.")
                .sourceKind("COURSE_MATERIAL")
                .excerptVerified(true)
                .build();

        List<SuggestionItem> result = service.ground(
                "PRJ301",
                "Hôm nay mình muốn học về kết nối cơ sở dữ liệu JDBC",
                List.of(),
                List.of(summary),
                "CHALLENGE"
        );

        assertThat(result).extracting(SuggestionItem::getChapterTitle)
                .containsExactly("Chapter 12: JDBC Database Access");
        assertThat(service.citedEvidence(result, List.of(summary))).isEmpty();
    }

    @Test
    void jdbcQuestionStaysEmptyWhenTheBookOnlyHasJpaChapters() {
        when(chapterOutlineService.suggestChapters("PRJ301")).thenReturn(List.of(
                chapter("jpa", "Chapter 19: Introducing Java Persistence API and Hibernate ORM", 560, "book"),
                chapter("mapping", "Chapter 20: Mapping Entities to Tables with JPA Annotations", 580, "book"),
                chapter("repo", "Chapter 21: Using JPA in Spring Framework Repositories", 600, "book")
        ));
        RagSourceEvidence summary = RagSourceEvidence.builder()
                .materialId("book")
                .chapter("Summary")
                .pageStart(601)
                .excerpt("JDBC is the lower-level API. This chapter then introduces Hibernate and the Java Persistence API.")
                .sourceKind("COURSE_MATERIAL")
                .excerptVerified(true)
                .build();

        assertThat(service.ground(
                "PRJ301",
                "Hôm nay mình muốn học về kết nối cơ sở dữ liệu JDBC",
                List.of(),
                List.of(summary),
                "CHALLENGE"
        )).isEmpty();
    }

    @Test
    void jdbcEvidenceCanSelectTheChapterThatActuallyContainsIt() {
        when(chapterOutlineService.suggestChapters("PRJ301")).thenReturn(List.of(
                chapter("access", "Connecting Applications to a Database", 240, "book"),
                chapter("jpa", "Chapter 19: Introducing Java Persistence API and Hibernate ORM", 560, "book")
        ));
        RagSourceEvidence jdbc = RagSourceEvidence.builder()
                .materialId("book")
                .chunkId("chunk-jdbc")
                .chapter("Connecting Applications to a Database")
                .excerpt("JDBC connects a Java application to a database with DriverManager, Connection, and PreparedStatement.")
                .sourceKind("COURSE_MATERIAL")
                .excerptVerified(true)
                .build();

        List<SuggestionItem> result = service.ground(
                "PRJ301",
                "Hôm nay mình muốn học về kết nối cơ sở dữ liệu JDBC",
                List.of(),
                List.of(jdbc),
                "CHALLENGE"
        );

        assertThat(result).extracting(SuggestionItem::getChapterTitle)
                .containsExactly("Connecting Applications to a Database");
        assertThat(service.citedEvidence(result, List.of(jdbc))).extracting(RagSourceEvidence::getChunkId)
                .containsExactly("chunk-jdbc");
    }

    @Test
    void listTuplePathSkipsContributorListAndKeepsRealCollectionChapters() {
        when(chapterOutlineService.suggestChapters("PFP191")).thenReturn(List.of(
                chapter("contributors", "Contributor List for Python Cookbook", 3, "textbook"),
                chapter("preface", "Preface", 5, "textbook"),
                chapter("lists", "Lists", 90, "textbook"),
                chapter("tuples", "Tuples", 110, "textbook"),
                chapter("dicts", "Dictionaries", 130, "textbook"),
                chapter("sets", "Sets", 150, "textbook"),
                chapter("files", "Files", 200, "textbook")
        ));

        List<SuggestionItem> result = service.ground(
                "PFP191",
                "Hôm nay mình muốn học List, Tuple, Dictionary, Set trong Python",
                List.of(),
                List.of(),
                "STANDARD"
        );

        assertThat(result).extracting(SuggestionItem::getChapterTitle)
                .containsExactly("Lists", "Tuples", "Dictionaries", "Sets");
        assertThat(result).extracting(SuggestionItem::getChapterTitle)
                .doesNotContain("Contributor List for Python Cookbook", "Preface", "Files");
    }

    @Test
    void weakListTokenAloneStillGroundsAListsChapter() {
        when(chapterOutlineService.suggestChapters("PFP191")).thenReturn(List.of(
                chapter("contributors", "Contributor List for Python Cookbook", 3, "textbook"),
                chapter("lists", "Lists", 90, "textbook"),
                chapter("files", "Files", 200, "textbook")
        ));

        List<SuggestionItem> result = service.ground(
                "PFP191",
                "Hôm nay mình muốn học list",
                List.of(),
                List.of(),
                "CHALLENGE"
        );

        assertThat(result).extracting(SuggestionItem::getChapterTitle).containsExactly("Lists");
    }

    @Test
    void jdbcMentionInsideBookConventionsIsNotALesson() {
        when(chapterOutlineService.suggestChapters("PRJ301")).thenReturn(List.of(
                chapter("conventions", "Conventions Used in This Book", 45, "book"),
                chapter("jdbc", "Chapter 12: JDBC Database Access", 240, "book")
        ));
        RagSourceEvidence conventions = RagSourceEvidence.builder()
                .materialId("book")
                .chunkId("chunk-conventions")
                .chapter("Conventions Used in This Book")
                .pageStart(45)
                .excerpt("Code listings use a monospace font. The examples mention JDBC, JPA, and servlet names.")
                .sourceKind("COURSE_MATERIAL")
                .excerptVerified(true)
                .build();

        List<SuggestionItem> result = service.ground(
                "PRJ301",
                "Hôm nay mình muốn học về kết nối cơ sở dữ liệu JDBC",
                List.of(),
                List.of(conventions),
                "CHALLENGE"
        );

        assertThat(result).extracting(SuggestionItem::getChapterTitle)
                .containsExactly("Chapter 12: JDBC Database Access");
        assertThat(service.citedEvidence(result, List.of(conventions))).isEmpty();
    }

    private static ChapterOutlineView chapter(String key, String title, int page, String materialId) {
        return ChapterOutlineView.builder()
                .chapterKey(key)
                .title(title)
                .sourceMaterialIds(List.of(materialId))
                .chunkCount(2)
                .approxChars(2500)
                .materialHealth("MATERIAL_OK")
                .pageStart(page)
                .build();
    }
}
