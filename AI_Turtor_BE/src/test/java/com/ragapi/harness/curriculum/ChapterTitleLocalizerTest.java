package com.ragapi.harness.curriculum;

import com.ragapi.harness.entity.CourseChapterOutline;
import com.ragapi.harness.repository.CourseChapterOutlineRepository;
import com.ragapi.harness.util.StudyLessonTitles;
import com.ragapi.service.llm.OpenRouterChatService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ChapterTitleLocalizerTest {

    private static final List<String> TITLES = List.of("Chapter 1. Introduction", "Chapter 2. Basic Computations");

    @Test
    void parsesTheModelAnswerAndDropsNumberingAndJunk() {
        String answer = "Đây là kết quả:\n[{\"i\": 1, \"vi\": \"Bài 1: Giới thiệu lập trình C\"},"
                + " {\"i\": 2, \"vi\": \"Các phép tính cơ bản.\"}, {\"i\": 9, \"vi\": \"ngoài danh sách\"}]";
        Map<String, String> names = ChapterTitleLocalizer.parse(answer, TITLES);

        assertEquals("Giới thiệu lập trình C", names.get(ChapterTitleLocalizer.key("Chapter 1. Introduction")));
        assertEquals("Các phép tính cơ bản", names.get(ChapterTitleLocalizer.key("Chapter 2. Basic Computations")));
        assertEquals(2, names.size());
    }

    @Test
    void namesKeepTheEnglishKeywordUnlessAlreadyShown() {
        String answer = "[{\"i\":1,\"vi\":\"Giới thiệu lập trình C\",\"en\":\"Introduction\"},"
                + "{\"i\":2,\"vi\":\"Dùng JSP để hiển thị nội dung\",\"en\":\"JSP\"}]";
        Map<String, String> names = ChapterTitleLocalizer.parse(answer, TITLES);

        assertEquals("Giới thiệu lập trình C (Introduction)", names.get(ChapterTitleLocalizer.key(TITLES.get(0))));
        assertEquals("Dùng JSP để hiển thị nội dung", names.get(ChapterTitleLocalizer.key(TITLES.get(1))));
    }

    @Test
    void namesFromAnOlderStyleAreWrittenAgain() {
        CourseChapterOutlineRepository repository = mock(CourseChapterOutlineRepository.class);
        OpenRouterChatService chat = mock(OpenRouterChatService.class);
        CourseChapterOutline outline = CourseChapterOutline.builder().courseId("PRO192")
                .title("Chapter 1. Loops").studentTitle("Vòng lặp").studentTitleSource("Chapter 1. Loops").build();
        when(repository.findByCourseIdOrderByTitleAsc("PRO192")).thenReturn(List.of(outline));
        when(chat.generateUtility(anyString())).thenReturn("[{\"i\":1,\"vi\":\"Vòng lặp\",\"en\":\"Loops\"}]");

        Map<String, String> names = new ChapterTitleLocalizer(repository, chat, 5000)
                .namesFor("PRO192", List.of("Chapter 1. Loops"));

        assertEquals("Vòng lặp (Loops)", names.get(ChapterTitleLocalizer.key("Chapter 1. Loops")));
        assertEquals(ChapterTitleLocalizer.STYLE, outline.getStudentTitleStyle());
    }

    @Test
    void unparsableAnswerGivesNoNames() {
        assertTrue(ChapterTitleLocalizer.parse("xin lỗi, tôi không thể", TITLES).isEmpty());
        assertTrue(ChapterTitleLocalizer.parse(null, TITLES).isEmpty());
    }

    @Test
    void promptSendsChapterSubjectsWithoutNumbering() {
        String prompt = ChapterTitleLocalizer.prompt(TITLES);
        assertTrue(prompt.contains("1. Introduction\n"));
        assertTrue(prompt.contains("2. Basic Computations\n"));
    }

    @Test
    void namesAreWrittenOnceAndStoredOnTheOutline() {
        CourseChapterOutlineRepository repository = mock(CourseChapterOutlineRepository.class);
        OpenRouterChatService chat = mock(OpenRouterChatService.class);
        CourseChapterOutline first = CourseChapterOutline.builder().courseId("PRF192").title(TITLES.get(0)).build();
        CourseChapterOutline second = CourseChapterOutline.builder().courseId("PRF192").title(TITLES.get(1)).build();
        when(repository.findByCourseIdOrderByTitleAsc("PRF192")).thenReturn(List.of(first, second));
        when(chat.generateUtility(anyString()))
                .thenReturn("[{\"i\":1,\"vi\":\"Giới thiệu lập trình C\"},{\"i\":2,\"vi\":\"Các phép tính cơ bản\"}]");
        ChapterTitleLocalizer localizer = new ChapterTitleLocalizer(repository, chat, 5000);

        Map<String, String> names = localizer.namesFor("PRF192", TITLES);

        assertEquals("Giới thiệu lập trình C", names.get(ChapterTitleLocalizer.key(TITLES.get(0))));
        assertEquals("Giới thiệu lập trình C", first.getStudentTitle());
        assertEquals(TITLES.get(0), first.getStudentTitleSource());
    }

    @Test
    void storedNamesAreReusedWithoutCallingTheModel() {
        CourseChapterOutlineRepository repository = mock(CourseChapterOutlineRepository.class);
        OpenRouterChatService chat = mock(OpenRouterChatService.class);
        CourseChapterOutline outline = CourseChapterOutline.builder().courseId("PFP191")
                .title("Chapter 1. Functions").studentTitle("Hàm trong Python")
                .studentTitleSource("Chapter 1. Functions").studentTitleStyle(ChapterTitleLocalizer.STYLE).build();
        when(repository.findByCourseIdOrderByTitleAsc("PFP191")).thenReturn(List.of(outline));
        ChapterTitleLocalizer localizer = new ChapterTitleLocalizer(repository, chat, 5000);

        Map<String, String> names = localizer.namesFor("PFP191", List.of("Chapter 1. Functions"));

        assertEquals("Hàm trong Python", names.get(ChapterTitleLocalizer.key("Chapter 1. Functions")));
        verify(chat, never()).generateUtility(anyString());
    }

    @Test
    void welcomeChipUsesTheStoredNameAndKeepsTheSourceForRetrieval() {
        List<String> lines = StudyLessonTitles.welcomeLines(TITLES,
                source -> source.equals(TITLES.get(1)) ? "Các phép tính cơ bản" : null);

        assertEquals("Bài 1: Giới thiệu || Chapter 1. Introduction", lines.get(0));
        assertEquals("Bài 2: Các phép tính cơ bản || Chapter 2. Basic Computations", lines.get(1));
    }
}
