package com.ragapi.dto;

import com.ragapi.util.TextSanitizer;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@Schema(description = "Code mentor response")
public class CodeMentorResponse {
    private String answer;
    private String mode;
    private Boolean assignmentSafetyApplied;
    private List<String> weakTopics;
    private String conversationId;
    private String userMessageId;
    private String assistantMessageId;
    private String groundingType;
    private String sourceDisclosure;
    private String supportLevel;
    private String teachingStrategy;
    private String teachingStrategyName;
    private String teachingStrategyReason;
    private Boolean teachingStrategyExploring;

    @Builder
    public CodeMentorResponse(
            String answer,
            String mode,
            Boolean assignmentSafetyApplied,
            List<String> weakTopics,
            String conversationId,
            String userMessageId,
            String assistantMessageId,
            String groundingType,
            String sourceDisclosure,
            String supportLevel,
            String teachingStrategy,
            String teachingStrategyName,
            String teachingStrategyReason,
            Boolean teachingStrategyExploring
    ) {
        setAnswer(answer);
        this.mode = mode;
        this.assignmentSafetyApplied = assignmentSafetyApplied;
        setWeakTopics(weakTopics);
        this.conversationId = conversationId;
        this.userMessageId = userMessageId;
        this.assistantMessageId = assistantMessageId;
        this.groundingType = groundingType;
        this.sourceDisclosure = sourceDisclosure;
        this.supportLevel = supportLevel;
        this.teachingStrategy = teachingStrategy;
        this.teachingStrategyName = teachingStrategyName;
        this.teachingStrategyReason = teachingStrategyReason;
        this.teachingStrategyExploring = teachingStrategyExploring;
    }

    public void setAnswer(String answer) {
        this.answer = TextSanitizer.cleanForStudentAnswer(answer);
    }

    public void setWeakTopics(List<String> weakTopics) {
        this.weakTopics = TextSanitizer.cleanList(weakTopics);
    }
}
