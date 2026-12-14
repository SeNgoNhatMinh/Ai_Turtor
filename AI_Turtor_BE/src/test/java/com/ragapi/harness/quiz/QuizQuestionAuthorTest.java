package com.ragapi.harness.quiz;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ragapi.harness.util.QuizMaterialGrounding.QuizPassage;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class QuizQuestionAuthorTest {
    @Test
    void preservesSourceLanguageInQuestionsAndAnswers() {
        QuizQuestionAuthor author = new QuizQuestionAuthor(null, null, new ObjectMapper());

        assertThat(author.sanitizeQuizText("意味は何ですか?"))
                .isEqualTo("意味は何ですか?");
        assertThat(author.sanitizeQuizText("Что означает энергия?"))
                .isEqualTo("Что означает энергия?");
        assertThat(author.sanitizeQuizText("한국어 문장"))
                .isEqualTo("한국어 문장");
    }

    @Test
    void rejectsDuplicateAndIncompleteMultipleChoiceOptionsBeforeGrading() throws Exception {
        QuizQuestionAuthor author = new QuizQuestionAuthor(null, null, new ObjectMapper());
        var payload = author.parseQuizPayload("""
                {"questions":[
                  {"type":"MULTIPLE_CHOICE","questionText":"JDBC connects to which resource?",
                   "options":["Database"," database ","Printer","Screen"],
                   "correctAnswer":"Database","evidenceQuote":"JDBC is a standard API for connecting Java applications to a relational database","sourcePassage":"P1"},
                  {"type":"MULTIPLE_CHOICE","questionText":"What does JDBC connect?",
                   "options":["Database","Printer","Screen"],
                   "correctAnswer":"Database","evidenceQuote":"JDBC is a standard API for connecting Java applications to a relational database","sourcePassage":"P1"}
                ]}
                """);
        List<QuizPassage> passages = List.of(new QuizPassage("P1", "material-1", "Chapter",
                "JDBC is a standard API for connecting Java applications to a relational database"));

        assertThat(author.normalizeQuestions(payload, 5, passages)).isEmpty();
    }

    @Test
    void rejectsAnswerKeyWithoutAnExplanationEvenWithARealQuote() throws Exception {
        QuizQuestionAuthor author = new QuizQuestionAuthor(null, null, new ObjectMapper());
        var payload = author.parseQuizPayload("""
                {"questions":[{"type":"MULTIPLE_CHOICE",
                  "questionText":"Which resource does JDBC connect Java applications to?",
                  "options":["Database","Printer","Screen","Keyboard"],
                  "correctAnswer":"Database",
                  "evidenceQuote":"JDBC is a standard API for connecting Java applications to a relational database",
                  "sourcePassage":"P1"}]}
                """);
        List<QuizPassage> passages = List.of(new QuizPassage("P1", "material-1", "Chapter",
                "JDBC is a standard API for connecting Java applications to a relational database"));

        assertThat(author.normalizeQuestions(payload, 5, passages)).isEmpty();
    }
}
