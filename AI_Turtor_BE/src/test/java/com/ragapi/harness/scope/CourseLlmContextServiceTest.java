package com.ragapi.harness.scope;

import com.ragapi.entity.Course;
import com.ragapi.entity.CourseLlmContext;
import com.ragapi.harness.curriculum.ChapterOutlineService;
import com.ragapi.harness.entity.KnowledgeCandidate;
import com.ragapi.harness.repository.KnowledgeCandidateRepository;
import com.ragapi.repository.CourseLlmContextRepository;
import com.ragapi.repository.CourseRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CourseLlmContextServiceTest {

    @Mock CourseLlmContextRepository repository;
    @Mock CourseRepository courseRepository;
    @Mock ChapterOutlineService chapterOutlineService;
    @Mock KnowledgeCandidateRepository knowledgeCandidateRepository;
    @InjectMocks CourseLlmContextService service;

    private static Course course() {
        return Course.builder().courseId("PRJ301").courseName("Java Web Application Development")
                .description("Servlet, JSP, MVC and session management.").build();
    }

    private static com.ragapi.dto.cotraining.ChapterOutlineView row(String title, int level) {
        return com.ragapi.dto.cotraining.ChapterOutlineView.builder().title(title).tocLevel(level).build();
    }

    @Test
    void approvedTopicMapUsesIndexedQuestionOnlyAndKeepsAnswerOutOfScopePrompt() {
        KnowledgeCandidate candidate = KnowledgeCandidate.builder()
                .question("Giải thích mô hình actor trong một hệ phân tán?")
                .answer("PRIVATE_ANSWER_BODY")
                .status("INDEXED")
                .build();
        when(knowledgeCandidateRepository.findIndexedQuestionSummaries("CS101"))
                .thenReturn(List.of(candidate));

        String map = service.approvedKnowledgeMap("CS101", "mô hình actor hoạt động thế nào?");

        assertThat(map).contains("mô hình actor").doesNotContain("PRIVATE_ANSWER_BODY");
    }

    @Test
    void materialMapListsEveryMainChapterNotTheFirstSubSections() {
        when(chapterOutlineService.suggestChapters("OSG202")).thenReturn(List.of(
                row("Cover", 0),
                row("PREFACE", 0),
                row("1 INTRODUCTION", 0),
                row("1.1 WHAT IS AN OPERATING SYSTEM?", 1),
                row("1.1.1 The Operating System as an Extended Machine", 2),
                row("2 PROCESSES AND THREADS", 0),
                row("10 CASE STUDY 1: UNIX, LINUX, AND ANDROID", 0)));

        String map = service.materialMap("OSG202");

        assertThat(map).contains("2 PROCESSES AND THREADS").contains("10 CASE STUDY 1: UNIX, LINUX, AND ANDROID")
                .doesNotContain("1.1.1 The Operating").doesNotContain("Cover").doesNotContain("PREFACE");
    }

    @Test
    void chaptersAtTheTopLevelAreKeptNotOnlyTheDeepestRow() {
        List<String> titles = CourseLlmContextService.outlineTitles(List.of(
                row("The Java Language Specification", 0),
                row("Table of Contents", 0),
                row("Chapter 1. Introduction", 0),
                row("Chapter 8. Classes", 0),
                row("Bibliography", 2)));

        assertThat(titles).containsExactly("Chapter 1. Introduction", "Chapter 8. Classes");
    }

    @Test
    void aBookSplitIntoPartsListsTheChaptersOfEachPart() {
        List<String> titles = CourseLlmContextService.outlineTitles(List.of(
                row("Copyright", 0),
                row("Introduction", 0),
                row("Who This Book Is For", 1),
                row("Part 1: Creating Enterprise Applications", 0),
                row("Chapter 3: Writing Your First Servlet", 1),
                row("Creating a Servlet Class", 2)));

        assertThat(titles).containsExactly("Part 1: Creating Enterprise Applications",
                "Chapter 3: Writing Your First Servlet");
    }

    @Test
    void aLongBookIsCoveredToItsLastChapterWithinTheBudget() {
        List<String> titles = new java.util.ArrayList<>();
        for (int chapter = 1; chapter <= 10; chapter++) {
            for (int section = 1; section <= 12; section++) {
                titles.add(chapter + "." + section + " SECTION TITLE OF CHAPTER " + chapter);
            }
        }
        titles.set(108, "10.1 UNIX AND LINUX");

        String map = CourseLlmContextService.coveringMap(titles, 1_500);

        assertThat(map.length()).isLessThanOrEqualTo(1_500);
        assertThat(map).contains("1.1 SECTION").contains("10.1 UNIX AND LINUX");
        assertThat(map.indexOf("1.1 SECTION")).isLessThan(map.indexOf("10.1 UNIX"));
    }

    @Test
    void chapterWordsAndNumbersGroupTheSameChapter() {
        String map = CourseLlmContextService.coveringMap(List.of(
                "Chapter 3: Writing Your First Servlet", "Chapter:4 Using JSPs", "Errata"), 80);

        assertThat(map).contains("Chapter 3").contains("Chapter:4");
    }

    @Test
    void withoutLevelsNumberedSubSectionsAreLeftOut() {
        when(chapterOutlineService.suggestChapters("OSG202")).thenReturn(List.of(
                row("1 Introduction", 0), row("1.2.3 History", 0), row("2 Case Study: Linux", 0)));

        assertThat(service.materialMap("OSG202")).contains("2 Case Study: Linux").doesNotContain("1.2.3 History");
    }

    @Test
    void draftComesFromTheSyllabusUntilTheAdminSavesOne() {
        when(courseRepository.findByCourseId("PRJ301")).thenReturn(Optional.of(course()));
        when(repository.findByCourseId("PRJ301")).thenReturn(Optional.empty());
        when(chapterOutlineService.suggestChapters("PRJ301")).thenReturn(List.of());

        var view = service.view("PRJ301");

        assertThat(view.saved()).isFalse();
        assertThat(view.markdown())
                .contains("PRJ301 — Java Web Application Development")
                .contains("Servlet, JSP, MVC")
                .contains("## Ngoài phạm vi");
    }

    @Test
    void savedMarkdownWinsOverTheDraft() {
        when(courseRepository.findByCourseId("PRJ301")).thenReturn(Optional.of(course()));
        when(repository.findByCourseId("PRJ301")).thenReturn(Optional.of(
                CourseLlmContext.builder().courseId("PRJ301").markdown("# Ngữ cảnh do admin viết").build()));

        var view = service.view("PRJ301");

        assertThat(view.saved()).isTrue();
        assertThat(view.markdown()).isEqualTo("# Ngữ cảnh do admin viết");
    }

    @Test
    void emptyOrUnknownCourseIsRejected() {
        assertThatThrownBy(() -> service.save("PRJ301", "   ", "admin"))
                .isInstanceOf(IllegalArgumentException.class);
        when(courseRepository.findByCourseId("NOPE")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.save("NOPE", "# x", "admin"))
                .isInstanceOf(IllegalArgumentException.class);
        verify(repository, never()).save(any());
    }

    @Test
    void tooLongMarkdownIsRejected() {
        String text = "x".repeat(CourseLlmContextService.MAX_MARKDOWN_LENGTH + 1);
        assertThatThrownBy(() -> service.save("PRJ301", text, "admin"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
