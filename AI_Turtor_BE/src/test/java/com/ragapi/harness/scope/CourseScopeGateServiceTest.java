package com.ragapi.harness.scope;

import com.ragapi.harness.util.PromptTokenBudget;
import com.ragapi.service.cache.SharedRedisCacheService;
import com.ragapi.service.llm.OpenRouterChatService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CourseScopeGateServiceTest {

    @Mock OpenRouterChatService chatService;
    @Mock CourseLlmContextService contextService;
    @Mock SharedRedisCacheService cache;
    @InjectMocks CourseScopeGateService gate;

    private static final String OSG_CONTEXT = """
            # Ngữ cảnh môn OSG202 — Hệ điều hành
            ## Cách hiểu từ ngữ trong môn
            - "chim cánh cụt" = Tux, linh vật của Linux
            """;

    @BeforeEach
    void setUp() {
        lenient().when(contextService.version(anyString())).thenReturn("v1");
        lenient().when(cache.get(anyString(), anyString(), eq(CourseScopeGateService.ScopeDecision.class)))
                .thenReturn(Optional.empty());
    }

    @Test
    void courseNicknameIsReadInCourseTerms() {
        when(contextService.promptContext("OSG202")).thenReturn(OSG_CONTEXT);
        when(chatService.generateUtility(anyString())).thenReturn("""
                {"verdict":"IN_COURSE","interpretedQuestion":"Linux (linh vật chim cánh cụt Tux) là gì?","reason":"Biệt danh của Linux","studentMessage":"Có phải bạn đang muốn hỏi về hệ điều hành Linux không?"}
                """);

        var decision = gate.assess("OSG202", "chim cánh cụt là gì?", "");

        assertThat(decision.outOfScope()).isFalse();
        assertThat(decision.rewrittenQuestion("chim cánh cụt là gì?")).contains("Linux");
        assertThat(decision.studentMessage()).startsWith("Có phải bạn");
        verify(cache).putGrouped(eq("course-scope-gate"), anyString(), eq("OSG202"), eq(decision), any());
    }

    @Test
    void unrelatedQuestionIsOutOfScopeWithoutRewrite() {
        when(contextService.promptContext("PRJ301")).thenReturn("# PRJ301 — Java Web");
        when(chatService.generateUtility(anyString())).thenReturn(
                "```json\n{\"verdict\":\"OUT_OF_SCOPE\",\"interpretedQuestion\":\"\",\"reason\":\"Không liên quan Java Web\"}\n```");

        var decision = gate.assess("PRJ301", "cá koi là gì", "");

        assertThat(decision.outOfScope()).isTrue();
        assertThat(decision.rewrittenQuestion("cá koi là gì")).isNull();
    }

    @Test
    void studyIntentAndDomainComeFromTheModelReading() {
        when(contextService.promptContext("PRJ301")).thenReturn("# PRJ301 — Java Web");
        when(chatService.generateUtility(anyString())).thenReturn("""
                {"verdict":"IN_COURSE","interpretedQuestion":"Học về Java Servlet","reason":"","studentMessage":"","studyIntent":"start_topic","domain":"web"}
                """);

        var decision = gate.assess("PRJ301", "nay mình học servlet", "");

        assertThat(decision.studyIntent()).isEqualTo(CourseScopeGateService.StudyIntent.START_TOPIC);
        assertThat(decision.domain()).isEqualTo("WEB");
    }

    @Test
    void unknownStudyIntentAndDomainFallBackSafely() {
        when(contextService.promptContext("PRJ301")).thenReturn("# PRJ301 — Java Web");
        when(chatService.generateUtility(anyString())).thenReturn("""
                {"verdict":"IN_COURSE","interpretedQuestion":"Servlet là gì?","reason":"","studyIntent":"SOMETHING","domain":"ASTROLOGY"}
                """);

        var decision = gate.assess("PRJ301", "Servlet là gì?", "");

        assertThat(decision.studyIntent()).isEqualTo(CourseScopeGateService.StudyIntent.QUESTION);
        assertThat(decision.domain()).isNull();
    }

    @Test
    void modelOutageKeepsTheNormalRouteAndIsNotCached() {
        when(contextService.promptContext("PRJ301")).thenReturn("# PRJ301");
        when(chatService.generateUtility(anyString())).thenReturn(null);

        var decision = gate.assess("PRJ301", "Servlet là gì?", "");

        assertThat(decision.verdict()).isEqualTo(CourseScopeGateService.Verdict.UNKNOWN);
        assertThat(decision.outOfScope()).isFalse();
        verify(cache, never()).putGrouped(anyString(), anyString(), anyString(), any(), any());
    }

    @Test
    void cachedDecisionSkipsTheModel() {
        var cached = new CourseScopeGateService.ScopeDecision(
                CourseScopeGateService.Verdict.OUT_OF_SCOPE, null, "cached");
        when(contextService.promptContext("PRJ301")).thenReturn("# PRJ301");
        when(cache.get(anyString(), anyString(), eq(CourseScopeGateService.ScopeDecision.class)))
                .thenReturn(Optional.of(cached));

        assertThat(gate.assess("PRJ301", "cá koi là gì", "")).isEqualTo(cached);
        verify(chatService, never()).generateUtility(anyString());
    }

    @Test
    void sameWordingIsNotTreatedAsARewrite() {
        var decision = new CourseScopeGateService.ScopeDecision(
                CourseScopeGateService.Verdict.IN_COURSE, "Servlet là gì?", "");
        assertThat(decision.rewrittenQuestion("  servlet là gì?  ")).isNull();
    }

    @Test
    void promptFitsTheGatewayBudgetWithALongContextAndHistory() {
        String prompt = CourseScopeGateService.prompt("OSG202",
                OSG_CONTEXT + "- dòng mô tả dài\n".repeat(800),
                "SV hỏi: tiến trình là gì\n".repeat(300),
                "chim cánh cụt là gì?");

        assertThat(prompt.length()).as("prompt chars").isLessThanOrEqualTo(10_000);
        assertThat(PromptTokenBudget.fit(prompt, 5000)).isEqualTo(prompt);
        assertThat(prompt).contains("chim cánh cụt là gì?").contains("Return ONLY one JSON object");
    }

    @Test
    void aTightProviderBudgetCutsTheContextNeverTheRules() {
        String prompt = CourseScopeGateService.prompt("OSG202",
                OSG_CONTEXT + "- dòng mô tả dài\n".repeat(800),
                "SV hỏi: tiến trình là gì\n".repeat(300),
                "chim cánh cụt là gì?");

        String fitted = PromptTokenBudget.fit(prompt, 2500);

        assertThat(fitted.length()).isLessThan(prompt.length());
        assertThat(fitted).contains("Rules:").contains("2. interpretedQuestion")
                .contains("Return ONLY one JSON object").contains("studentMessage: rule 8");
    }

    @Test
    void aRefusalIsOverturnedWhenTheRecheckFindsACourseConcept() {
        when(contextService.promptContext("OSG202")).thenReturn(OSG_CONTEXT);
        when(chatService.generateUtility(anyString())).thenReturn(
                "{\"courseReading\":\"\",\"verdict\":\"OUT_OF_SCOPE\",\"reason\":\"không liên quan\",\"studentMessage\":\"Câu này ngoài môn.\"}",
                "{\"courseQuestion\":\"Linux là gì?\",\"studentMessage\":\"Có phải bạn muốn hỏi về Linux không?\"}");

        var decision = gate.assess("OSG202", "chim cánh cụt là gì", "SV hỏi: tiến trình là gì");

        assertThat(decision.verdict()).isEqualTo(CourseScopeGateService.Verdict.IN_COURSE);
        assertThat(decision.rewrittenQuestion("chim cánh cụt là gì")).isEqualTo("Linux là gì?");
        assertThat(decision.studentMessage()).startsWith("Có phải bạn");
    }

    @Test
    void aRefusalStaysWhenTheRecheckFindsNothing() {
        when(contextService.promptContext("OSG202")).thenReturn(OSG_CONTEXT);
        when(chatService.generateUtility(anyString())).thenReturn(
                "{\"verdict\":\"OUT_OF_SCOPE\",\"reason\":\"không liên quan\",\"studentMessage\":\"Câu này ngoài môn.\"}",
                "{\"courseQuestion\":\"\",\"studentMessage\":\"\"}");

        var decision = gate.assess("OSG202", "cá koi là gì", "");

        assertThat(decision.outOfScope()).isTrue();
        assertThat(decision.studentMessage()).isEqualTo("Câu này ngoài môn.");
    }

    @Test
    void theChapterListFromTheMaterialsFollowsTheAdminText() {
        String context = CourseScopeGateService.withMaterialMap("# OSG202\n" + "x".repeat(5000),
                "- 2 PROCESSES AND THREADS\n- 10 CASE STUDY 1: UNIX, LINUX, AND ANDROID");

        assertThat(context).endsWith("- 10 CASE STUDY 1: UNIX, LINUX, AND ANDROID")
                .contains("Chapters of the course material");
        assertThat(context.length()).isLessThan(2_600);
    }

    @Test
    void echoOfTheStudentMessageIsNotADecision() {
        when(contextService.promptContext("OSG202")).thenReturn(OSG_CONTEXT);
        when(chatService.generateUtility(anyString())).thenReturn("""
                {"verdict":"OUT_OF_SCOPE","interpretedQuestion":"","reason":"short, Vietnamese","studentMessage":"chim cánh cụt là gì"}
                """);

        var decision = gate.assess("OSG202", "chim cánh cụt là gì?", "");

        assertThat(decision.verdict()).isEqualTo(CourseScopeGateService.Verdict.UNKNOWN);
        verify(cache, never()).putGrouped(anyString(), anyString(), anyString(), any(), any());
    }

    @Test
    void promptKnowsACourseOnlyThroughTheAdminContext() {
        String prompt = CourseScopeGateService.prompt("PRJ301", "# PRJ301 - Servlet, JSP", "", "câu hỏi");

        assertThat(prompt).doesNotContain("Linux").doesNotContain("cánh cụt")
                .doesNotContain("Tomcat").doesNotContain("koi");
    }

    @Test
    void outOfScopeKeepsTheRefusalTheModelWrote() {
        var decision = CourseScopeGateService.parse(
                "{\"verdict\":\"OUT_OF_SCOPE\",\"reason\":\"x\",\"studentMessage\":\"Câu này ngoài môn.\"}");

        assertThat(decision.outOfScope()).isTrue();
        assertThat(decision.studentMessage()).isEqualTo("Câu này ngoài môn.");
    }

    @Test
    void chatAndUnclearMessagesAreAnsweredByTheModelWithoutRetrieval() {
        var social = CourseScopeGateService.parse("{\"verdict\":\"SOCIAL\",\"studentMessage\":\"Không có gì nhé!\"}");
        var unclear = CourseScopeGateService.parse("{\"verdict\":\"UNCLEAR\",\"studentMessage\":\"Bạn muốn hỏi phần nào?\"}");
        var greeting = CourseScopeGateService.parse("{\"verdict\":\"GREETING\"}");

        assertThat(social.answeredWithoutRetrieval()).isTrue();
        assertThat(social.studentMessage()).isEqualTo("Không có gì nhé!");
        assertThat(unclear.answeredWithoutRetrieval()).isTrue();
        assertThat(greeting.verdict()).isEqualTo(CourseScopeGateService.Verdict.GREETING);
        assertThat(greeting.answeredWithoutRetrieval()).isFalse();
    }

    @Test
    void unknownVerdictIsNotTrusted() {
        assertThat(CourseScopeGateService.parse("{\"verdict\":\"MAYBE\"}").verdict())
                .isEqualTo(CourseScopeGateService.Verdict.UNKNOWN);
        assertThat(CourseScopeGateService.parse("no json here").verdict())
                .isEqualTo(CourseScopeGateService.Verdict.UNKNOWN);
    }
}
