package com.ragapi.harness.scope;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;

import static org.junit.jupiter.api.Assertions.*;

class HarnessGuardrailsServiceTest {

    @Test
    void builtInFileNamesTheCourseInTheOffTopicReply() {
        HarnessGuardrailsService service = new HarnessGuardrailsService("");

        String reply = service.offTopicReply(null, "OSG202");

        assertTrue(reply.contains("không liên quan đến môn OSG202"), reply);
        assertFalse(reply.contains("{course}"));
        assertFalse(service.current().scopeRules().isEmpty());
        assertFalse(service.current().answerRules().isEmpty());
    }

    @Test
    void modelReplyIsKeptOnlyWhenItAlreadyNamesTheCourse() {
        HarnessGuardrailsService service = new HarnessGuardrailsService("");

        assertEquals("Câu này ngoài môn OSG202 nhé.", service.offTopicReply("Câu này ngoài môn OSG202 nhé.", "OSG202"));
        String prefixed = service.offTopicReply("Mình chỉ hỗ trợ việc học thôi.", "OSG202");
        assertTrue(prefixed.startsWith(service.current().offTopicReplyFor("OSG202")), prefixed);
        assertTrue(prefixed.endsWith("Mình chỉ hỗ trợ việc học thôi."));
    }

    @Test
    void parsesOnlyTheThreeSectionsAndIgnoresComments() {
        HarnessGuardrailsService.Guardrails rules = HarnessGuardrailsService.parse("""
                # Title
                <!-- - not a rule -->
                ## Off-topic reply
                Ngoài môn {course}.
                ## Scope rules
                - rule A
                plain text is not a rule
                ## Answer rules
                * rule B
                ## Other
                - rule C
                """, "test");

        assertEquals("Ngoài môn PRJ301.", rules.offTopicReplyFor("PRJ301"));
        assertEquals(java.util.List.of("rule A"), rules.scopeRules());
        assertEquals(java.util.List.of("rule B"), rules.answerRules());
    }

    @Test
    void emptyFileFallsBackToTheDefaultReplyAndNoRules() {
        HarnessGuardrailsService.Guardrails rules = HarnessGuardrailsService.parse("", "test");

        assertTrue(rules.offTopicReplyFor("OSG202").contains("OSG202"));
        assertEquals("", HarnessGuardrailsService.block("T", rules.answerRules()));
    }

    @Test
    void externalFileIsReadAgainAfterItChanges(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("guardrails.md");
        Files.writeString(file, "## Answer rules\n- first\n", StandardCharsets.UTF_8);
        HarnessGuardrailsService service = new HarnessGuardrailsService(file.toString());
        assertTrue(service.answerRulesBlock().contains("- first"));

        Files.writeString(file, "## Answer rules\n- second\n", StandardCharsets.UTF_8);
        Files.setLastModifiedTime(file, FileTime.fromMillis(System.currentTimeMillis() + 5_000));

        assertTrue(service.answerRulesBlock().contains("- second"));
        assertFalse(service.answerRulesBlock().contains("- first"));
    }

    @Test
    void builtInSystemPromptLimitsTheModelToTheGivenData() {
        String system = new HarnessGuardrailsService("").systemPrompt();

        assertTrue(system.contains("Use ONLY the data given in this request"), system);
        assertTrue(system.contains("Never invent"), system);
        assertFalse(system.contains("<!--"));
    }

    @Test
    void systemPromptSectionKeepsItsLinesAndFallsBackToTheDefault() {
        HarnessGuardrailsService.Guardrails custom = HarnessGuardrailsService.parse("""
                ## System prompt
                Line one.
                2. Line two.
                """, "test");
        HarnessGuardrailsService.Guardrails none = HarnessGuardrailsService.parse("## Answer rules\n- a\n", "test");

        assertEquals("Line one.\n2. Line two.", custom.systemPrompt());
        assertEquals(HarnessGuardrailsService.defaultSystemPrompt(), none.systemPrompt());
    }

    @Test
    void missingExternalFileFallsBackToTheBuiltInFile(@TempDir Path dir) {
        HarnessGuardrailsService service = new HarnessGuardrailsService(dir.resolve("none.md").toString());

        assertTrue(service.current().source().startsWith("classpath:"));
    }
}
