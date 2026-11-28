package com.ragapi.harness.curriculum;

import com.ragapi.entity.CourseMaterial;
import com.ragapi.harness.util.ChapterHeadingUtils;
import com.ragapi.harness.util.StudyLessonTitles;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Chapter detection for course files without PDF bookmarks. */
class TextChapterDetectorTest {

    private static String filler(String word) {
        return (word + " body text that explains the topic in detail. ").repeat(40);
    }

    private static List<String> titles(String content) {
        return TextChapterDetector.detect(content).stream().map(TextChapterDetector.TextHeading::title).toList();
    }

    @Test
    void lessonLabelsWithoutPunctuationAreChapters() {
        String content = "Lesson 1 Variables and Types\n" + filler("a") + "\nLesson 2 Control Flow\n" + filler("b");
        assertEquals(List.of("Chapter 1. Variables and Types", "Chapter 2. Control Flow"), titles(content));
    }

    @Test
    void labelOnlyLineTakesTheTitleFromTheNextLine() {
        String content = "CHAPTER 1\n\nThe Way of the Program\n" + filler("a")
                + "\nCHAPTER 2\nVariables, expressions and statements\n" + filler("b");
        assertEquals(List.of("Chapter 1. The Way of the Program", "Chapter 2. Variables, expressions and statements"),
                titles(content));
    }

    @Test
    void sentencesStartingWithChapterAreNotHeadings() {
        String content = "Chapter 3 shows how the loop works and why it stops when the counter reaches the limit set before\n"
                + "Chapter 4 is short\n";
        assertTrue(TextChapterDetector.labelledHeadings(content).stream()
                .noneMatch(heading -> heading.number() == 3));
    }

    @Test
    void printedTableOfContentsIsLocatedInTheBody() {
        String content = "Programming Fundamentals\nContents\n"
                + "1. Introduction ............ 3\n"
                + "2. Data Types .............. 9\n"
                + "3. Loops ................... 15\n"
                + "\n1. Introduction\n" + filler("a")
                + "\n2. Data Types\n" + filler("b")
                + "\n3. Loops\n" + filler("c");
        assertEquals("table-of-contents", TextChapterDetector.strategy(content));
        List<TextChapterDetector.TextHeading> headings = TextChapterDetector.detect(content);
        assertEquals(List.of("Chapter 1. Introduction", "Chapter 2. Data Types", "Chapter 3. Loops"),
                headings.stream().map(TextChapterDetector.TextHeading::title).toList());
        assertTrue(headings.get(0).offset() > content.indexOf("3. Loops ...."), "body heading, not the TOC line");
    }

    @Test
    void numberedHeadingsNeedRealSectionsBetweenThem() {
        String content = "1 Getting Started\n" + filler("a")
                + "\n1. first point\n2. second point\n"
                + "\n2 Variables\n" + filler("b")
                + "\n3 Functions\n" + filler("c");
        assertEquals("numbered", TextChapterDetector.strategy(content));
        assertEquals(List.of("Chapter 1. Getting Started", "Chapter 2. Variables", "Chapter 3. Functions"),
                titles(content));
    }

    @Test
    void shortNumberedListIsNotAnOutline() {
        assertTrue(titles("1. Open the IDE\n2. Create a file\n3. Run it\n").isEmpty());
    }

    @Test
    void detectedChaptersSurviveTheWelcomeFilters() {
        String content = "Contents\n1. Introduction ..... 3\n2. Basic Computations ..... 9\n"
                + "\n1. Introduction\n" + filler("a") + "\n2. Basic Computations\n" + filler("b");
        List<String> studyTitles = titles(content).stream().filter(ChapterHeadingUtils::isStudyUnitTitle).toList();
        assertEquals(2, StudyLessonTitles.welcomeLines(studyTitles).size());
    }

    @Test
    void materialNamedOnlyByCourseCodeUsesItsFileNameOrFirstHeading() {
        CourseMaterial byFile = new CourseMaterial();
        byFile.setTitle("PRF192");
        byFile.setSourceFileName("PRF192_Pointers and Arrays.pdf");
        byFile.setContent("some text");
        assertEquals("Pointers and Arrays", ChapterOutlineReader.materialLessonTitle(byFile));

        CourseMaterial byHeading = new CourseMaterial();
        byHeading.setTitle("PFP191");
        byHeading.setSourceFileName("PFP191.pdf");
        byHeading.setContent("1\nPFP191\nPython Functions and Modules\nA function is a named block.");
        assertEquals("Python Functions and Modules", ChapterOutlineReader.materialLessonTitle(byHeading));
    }

    @Test
    void cleanMaterialTitleStripsCourseCodeAndExtension() {
        assertEquals("Chapter 3 - Arrays", ChapterOutlineReader.cleanMaterialTitle("PRF192_Chapter 3 - Arrays.pdf"));
        assertEquals("", ChapterOutlineReader.cleanMaterialTitle("PFP191"));
    }
}
