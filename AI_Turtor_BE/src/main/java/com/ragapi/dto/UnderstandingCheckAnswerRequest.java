package com.ragapi.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class UnderstandingCheckAnswerRequest {
    private String userId;
    private String selectedKey;
    /** Zero-based index of the quiz item inside the AI answer (Q1 = 0). */
    private Integer quizIndex;
    /** Text of the clicked option; when it matches one option, grading follows the text. */
    private String selectedText;

    public UnderstandingCheckAnswerRequest(String userId, String selectedKey, Integer quizIndex) {
        this(userId, selectedKey, quizIndex, null);
    }
}
