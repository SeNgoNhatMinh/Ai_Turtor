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
    void reviewedKnowledgeQuestionIsVisibleAndNotBlockedByScopeGuess() {
        when(contextService.promptContext("CS101")).thenReturn("# Course context\n## Topics\n- Basic algorithms");
        when(contextService.approvedKnowledgeMap("CS101", "Explain actor model"))
                .thenReturn("- Explain actor model in distributed systems?");
        when(chatService.generateUtility(anyString())).thenReturn(
                "{\"verdict\":\"OUT_OF_SCOPE\",\"reason\":\"Not in textbook\"}",
                "{\"inCourse\":true,\"courseQuestion\":\"Explain actor model in distributed systems?\",\"studentMessage\":\"\"}");

        var decision = gate.assess("CS101", "Explain actor model", "");

        assertThat(decision.verdict()).isEqualTo(CourseScopeGateService.Verdict.IN_COURSE);
        var prompts = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(chatService).generateUtility(prompts.capture());
        assertThat(prompts.getAllValues()).allSatisfy(prompt ->
                assertThat(prompt).contains("Explain actor model in distributed systems?"));
    }

    @Test
    void indexedPyTorchQuestionIsExceptionToBroadMachineLearningExclusion() {
        String question = "pytorch là gì";
        when(contextService.promptContext("PFP191")).thenReturn("""
                # PFP191
                ## Ngoài phạm vi
                - Machine Learning và Deep Learning.
                - Django, Flask và FastAPI chuyên sâu.
                """);
        when(contextService.approvedKnowledgeMap("PFP191", question))
                .thenReturn("- pytorch là gì ? nó được dùng để làm gì ?");
        when(chatService.generateUtility(anyString())).thenReturn(
                "{\"verdict\":\"OUT_OF_SCOPE\",\"reason\":\"Machine Learning excluded\"}");

        var decision = gate.assess("PFP191", question, "");

        assertThat(decision.verdict()).isEqualTo(CourseScopeGateService.Verdict.IN_COURSE);
        assertThat(decision.interpretedQuestion()).isEqualTo(question);
        verify(chatService).generateUtility(anyString());
    }

    @Test
    void exactIndexedApprovedQuestionOverrulesTwoModelScopeRefusals() {
        String question = "Explain actor model in distributed systems?";
        when(contextService.promptContext("CS101")).thenReturn("# CS101\n## Topics\n- Basic algorithms");
        when(contextService.approvedKnowledgeMap("CS101", question))
                .thenReturn("- Explain actor model in distributed systems?");
        when(chatService.generateUtility(anyString())).thenReturn(
                "{\"verdict\":\"OUT_OF_SCOPE\",\"reason\":\"Not in textbook\"}",
                "{\"inCourse\":false,\"courseQuestion\":\"\"}");

        var decision = gate.assess("CS101", question, "");

        assertThat(decision.verdict()).isEqualTo(CourseScopeGateService.Verdict.IN_COURSE);
        assertThat(decision.interpretedQuestion()).isEqualTo(question);
    }

    @Test
    void unrelatedQuestionDoesNotInheritApprovedScope() {
        String question = "Explain marine ecology?";
        when(contextService.promptContext("CS101")).thenReturn("# CS101");
        when(contextService.approvedKnowledgeMap("CS101", question))
                .thenReturn("- Explain actor model in distributed systems?");
        when(chatService.generateUtility(anyString())).thenReturn(
                "{\"verdict\":\"OUT_OF_SCOPE\"}",
                "{\"inCourse\":false}");

        assertThat(gate.assess("CS101", question, "").outOfScope()).isTrue();
    }

    @Test
    void approvedTopicDoesNotOverrideExplicitAdminExclusion() {
        when(contextService.promptContext("CS101")).thenReturn("""
                # CS101
                ## Out of scope
                - The actor model is excluded from this course.
                """);
        when(contextService.approvedKnowledgeMap("CS101", "Explain actor model"))
                .thenReturn("- Explain actor model in distributed systems?");
        when(chatService.generateUtility(anyString())).thenReturn(
                "{\"verdict\":\"IN_COURSE\",\"interpretedQuestion\":\"Explain actor model\"}",
                "{\"status\":\"EXCLUDED\"}");

        assertThat(gate.assess("CS101", "Explain actor model", "").outOfScope()).isTrue();
    }

    @Test
    void newlyIndexedTopicChangesScopeCacheKey() {
        String question = "Explain actor model";
        when(contextService.promptContext("CS101")).thenReturn("# CS101");
        when(contextService.approvedKnowledgeMap("CS101", question))
                .thenReturn("", "- Explain actor model in distributed systems?");
        when(chatService.generateUtility(anyString()))
                .thenReturn("{\"verdict\":\"IN_COURSE\",\"interpretedQuestion\":\"Explain actor model\"}");

        gate.assess("CS101", question, "");
        gate.assess("CS101", question, "");

        var keys = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(cache, org.mockito.Mockito.times(2)).get(
                eq("course-scope-gate"), keys.capture(), eq(CourseScopeGateService.ScopeDecision.class));
        assertThat(keys.getAllValues().get(0)).isNotEqualTo(keys.getAllValues().get(1));
    }

    @Test
    void verifiedSourceLessonDoesNotDependOnScopeModelGuess() {
        when(contextService.promptContext("PRJ301")).thenReturn("# PRJ301 — Java Web");

        var decision = gate.assessVerifiedLesson("PRJ301",
                "Tôi muốn tìm hiểu về Bài 2: Sử dụng Web Container.");

        assertThat(decision.verdict()).isEqualTo(CourseScopeGateService.Verdict.IN_COURSE);
        verify(chatService, never()).generateUtility(anyString());
    }

    @Test
    void verifiedSourceLessonStillHonorsExplicitAdminExclusion() {
        when(contextService.promptContext("PRJ301")).thenReturn("""
                # PRJ301
                ## Ngoài phạm vi
                - Chủ đề X không được giảng trong môn này.
                """);
        when(chatService.generateUtility(anyString())).thenReturn("{\"status\":\"EXCLUDED\"}");

        var decision = gate.assessVerifiedLesson("PRJ301", "Bài 2: Chủ đề X");

        assertThat(decision.verdict()).isEqualTo(CourseScopeGateService.Verdict.OUT_OF_SCOPE);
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
    void exerciseRequestIsNotClassifiedAsTopiclessStudyStart() {
        when(contextService.promptContext("CEA201")).thenReturn("# CEA201 — Computer Architecture");
        when(chatService.generateUtility(anyString())).thenReturn("""
                {"verdict":"IN_COURSE","interpretedQuestion":"Bài tập về Cache Memory",
                 "reason":"Luyện tập bài vừa học","studyIntent":"PRACTICE","domain":"GENERAL_STUDY"}
                """);

        var decision = gate.assess("CEA201", "cho tôi bài tập luyện tập",
                "- Student: Bắt đầu bài 2: Cache Memory");

        assertThat(decision.studyIntent()).isEqualTo(CourseScopeGateService.StudyIntent.PRACTICE);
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
                "{\"inCourse\":true,\"courseQuestion\":\"Linux là gì?\",\"studentMessage\":\"Có phải bạn muốn hỏi về Linux không?\"}");

        var decision = gate.assess("OSG202", "chim cánh cụt là gì", "SV hỏi: tiến trình là gì");

        assertThat(decision.verdict()).isEqualTo(CourseScopeGateService.Verdict.IN_COURSE);
        assertThat(decision.rewrittenQuestion("chim cánh cụt là gì")).isEqualTo("Linux là gì?");
        assertThat(decision.studentMessage()).startsWith("Có phải bạn");
    }

    @Test
    void unfamiliarDetailOfNamedCourseConceptIsNotRefusedJustBecauseWordingStaysTheSame() {
        when(contextService.promptContext("TEST101"))
                .thenReturn("# Software design\n## Topics\n- Object-oriented design\n");
        when(chatService.generateUtility(anyString())).thenReturn(
                "{\"verdict\":\"OUT_OF_SCOPE\",\"reason\":\"Unknown method\"}",
                "{\"inCourse\":true,\"courseQuestion\":\"How does hypotheticalMethod() work in object-oriented design?\",\"studentMessage\":\"\"}");

        String question = "How does hypotheticalMethod() work in object-oriented design?";
        var decision = gate.assess("TEST101", question, "");

        assertThat(decision.verdict()).isEqualTo(CourseScopeGateService.Verdict.IN_COURSE);
        assertThat(decision.rewrittenQuestion(question)).isNull();
        assertThat(decision.interpretedQuestion()).isEqualTo(question);
        var prompts = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(chatService, org.mockito.Mockito.times(2)).generateUtility(prompts.capture());
        assertThat(prompts.getAllValues().get(1)).contains("unfamiliar, invented, or undocumented detail");
    }

    @Test
    void recheckWithoutExplicitInCourseDecisionCannotOverturnRefusal() {
        when(contextService.promptContext("TEST101"))
                .thenReturn("# Course\n## Topics\n- Organic chemistry\n");
        when(chatService.generateUtility(anyString())).thenReturn(
                "{\"verdict\":\"OUT_OF_SCOPE\"}",
                "{\"courseQuestion\":\"Organic chemistry\"}");

        assertThat(gate.assess("TEST101", "Unrelated question?", "").outOfScope()).isTrue();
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
    void inCourseReadingSurvivesAnEchoInTheOptionalStudentMessage() {
        when(contextService.promptContext("TEST101")).thenReturn("# Python\nInput and numeric types");
        when(chatService.generateUtility(anyString())).thenReturn("""
                {"verdict":"IN_COURSE","interpretedQuestion":"How to convert input text to an integer?", "studyIntent":"FOLLOW_UP", "studentMessage":"Vậy nếu cần số nguyên thì sao?"}
                """);

        var decision = gate.assess("TEST101", "Vậy nếu cần số nguyên thì sao?", "- Student: input() returns text");

        assertThat(decision.verdict()).isEqualTo(CourseScopeGateService.Verdict.IN_COURSE);
        assertThat(decision.interpretedQuestion()).isEqualTo("How to convert input text to an integer?");
        assertThat(decision.studentMessage()).isNull();
    }

    @Test
    void compactScopePromptKeepsTheStudentTopicWithALongTutorReply() {
        String history = "- Student topic: Đang học về hàm input trong Python\n"
                + "- Student topic: Vậy chuyển sang số nguyên thế nào?\n"
                + "- Student: input() trả về gì?\n- Tutor: " + "Giải thích từ tài liệu. ".repeat(45);

        String compact = CourseScopeGateService.scopeHistory(history);

        assertThat(compact).contains("Student topic: Đang học về hàm input trong Python");
        assertThat(compact).contains("Student topic: Vậy chuyển sang số nguyên thế nào?");
        assertThat(compact.length()).isLessThanOrEqualTo(701);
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

    @Test
    void exclusionAfterLongCourseDescriptionOverridesAnInCourseReading() {
        String context = "# Course\n" + "Course description.\n".repeat(180)
                + "\n## Ngoài phạm vi\n- Distributed microservices require additional sources.\n";
        when(contextService.promptContext("TEST101")).thenReturn(context);
        when(chatService.generateUtility(anyString())).thenReturn(
                "{\"verdict\":\"IN_COURSE\",\"interpretedQuestion\":\"Microservices\"}",
                "{\"status\":\"EXCLUDED\",\"allowedQuestion\":\"\"}");

        var result = gate.assess("TEST101", "mincro service là gì?", "");

        assertThat(result.verdict()).isEqualTo(CourseScopeGateService.Verdict.OUT_OF_SCOPE);
        assertThat(CourseScopeGateService.exclusionSections(context))
                .contains("Distributed microservices require additional sources");
        var prompts = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(chatService, org.mockito.Mockito.times(2)).generateUtility(prompts.capture());
        assertThat(prompts.getAllValues().get(1))
                .contains("Distributed microservices require additional sources")
                .contains("mincro service là gì?");
    }

    @Test
    void recheckCannotOverrideAnExplicitExclusion() {
        when(contextService.promptContext("TEST101"))
                .thenReturn("# Course\n## Out of scope\n- Quantum devices need additional sources.");
        when(chatService.generateUtility(anyString())).thenReturn(
                "{\"verdict\":\"OUT_OF_SCOPE\"}",
                "{\"inCourse\":true,\"courseQuestion\":\"Quantum device architecture?\"}",
                "{\"status\":\"EXCLUDED\"}");

        assertThat(gate.assess("TEST101", "quntum devices?", "").outOfScope()).isTrue();
        verify(chatService, org.mockito.Mockito.times(3)).generateUtility(anyString());
    }

    @Test
    void mixedQuestionCanOnlyRetrieveThePermittedPart() {
        when(contextService.promptContext("TEST101"))
                .thenReturn("# Course\n## Exclusions\n- Distributed systems need additional sources.");
        when(chatService.generateUtility(anyString())).thenReturn(
                "{\"verdict\":\"IN_COURSE\",\"interpretedQuestion\":\"Compare local and distributed storage\"}",
                "{\"status\":\"MIXED\",\"allowedQuestion\":\"Explain local storage\"}",
                "{\"status\":\"ALLOWED\"}");

        var result = gate.assess("TEST101", "Compare local and distributed storage", "");

        assertThat(result.verdict()).isEqualTo(CourseScopeGateService.Verdict.IN_COURSE);
        assertThat(result.rewrittenQuestion("Compare local and distributed storage"))
                .isEqualTo("Explain local storage");
    }

    @Test
    void unavailableExclusionCheckDoesNotAuthorizeTheQuestion() {
        when(contextService.promptContext("TEST101"))
                .thenReturn("# Course\n## Ngoài phạm vi\n- Advanced surgery is excluded.");
        when(chatService.generateUtility(anyString())).thenReturn(
                "{\"verdict\":\"IN_COURSE\",\"interpretedQuestion\":\"Advanced surgery\"}", null);

        assertThat(gate.assess("TEST101", "Advanced surgery?", "").verdict())
                .isEqualTo(CourseScopeGateService.Verdict.UNKNOWN);
        verify(cache, never()).putGrouped(anyString(), anyString(), anyString(), any(), any());
    }

    @Test
    void changedAdministratorTextInvalidatesTheDecisionEvenWhenTimestampIsUnchanged() {
        when(contextService.promptContext("TEST101")).thenReturn(
                "# Course\n## Outside scope\n- Topic A.",
                "# Course\n## Outside scope\n- Topic B.");
        when(chatService.generateUtility(anyString())).thenReturn(
                "{\"verdict\":\"IN_COURSE\"}", "{\"verdict\":\"IN_COURSE\"}");

        gate.assess("TEST101", "Explain Topic B", "");
        gate.assess("TEST101", "Explain Topic B", "");

        var keys = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(cache, org.mockito.Mockito.times(2))
                .get(eq("course-scope-gate"), keys.capture(), eq(CourseScopeGateService.ScopeDecision.class));
        assertThat(keys.getAllValues().get(0)).isNotEqualTo(keys.getAllValues().get(1));
    }

    @Test
    void nestedPolicyHeadingsRemainInTheExclusionSection() {
        String markdown = "# Course\n## Ngoài phạm vi\n### Chưa đủ nguồn\n- Topic A\n"
                + "### Không dạy\n- Topic B\n## Hướng dẫn dạy\n- Topic C";

        assertThat(CourseScopeGateService.exclusionSections(markdown))
                .contains("Topic A", "Topic B").doesNotContain("Topic C");
    }

    @Test
    void refusalRecheckReadsLateAdministratorAliasesInAnUnrelatedDiscipline() {
        String context = "# Biology course\n" + "Learning objective.\n".repeat(200)
                + "\n## Thuật ngữ sinh học\n- pin năng lượng = ty thể\n";
        when(contextService.promptContext("BIO101")).thenReturn(context);
        when(chatService.generateUtility(anyString())).thenReturn(
                "{\"verdict\":\"OUT_OF_SCOPE\",\"studentMessage\":\"Ngoài môn.\"}",
                "{\"inCourse\":true,\"courseQuestion\":\"Ty thể là gì?\",\"studentMessage\":\"Bạn muốn hỏi về ty thể?\"}");

        var result = gate.assess("BIO101", "pin năng lượng là gì?", "");

        assertThat(result.verdict()).isEqualTo(CourseScopeGateService.Verdict.IN_COURSE);
        var prompts = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(chatService, org.mockito.Mockito.times(2)).generateUtility(prompts.capture());
        assertThat(prompts.getAllValues().get(1)).contains("pin năng lượng = ty thể");
        assertThat(CourseScopeGateService.withTerminologyMap(context, "- Cell biology").length())
                .isLessThanOrEqualTo(3_750);
    }
}
