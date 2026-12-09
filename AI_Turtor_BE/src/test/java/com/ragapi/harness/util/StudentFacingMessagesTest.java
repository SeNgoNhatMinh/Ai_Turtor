package com.ragapi.harness.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StudentFacingMessagesTest {

    @Test
    void insufficientMaterialIsTheModelsProtocolMarkerNotItsWording() {
        assertTrue(StudentFacingMessages.isInsufficientMaterialAnswer("[[NOT_IN_MATERIAL]]"));
        assertTrue(StudentFacingMessages.isInsufficientMaterialAnswer("  [[NOT_IN_MATERIAL]] "));
        assertFalse(StudentFacingMessages.isInsufficientMaterialAnswer(
                "Tài liệu hiện có không cung cấp định nghĩa về con trỏ."));
        assertFalse(StudentFacingMessages.isInsufficientMaterialAnswer(
                "JSP không được trình duyệt thực thi trực tiếp."));
        assertFalse(StudentFacingMessages.isInsufficientMaterialAnswer(null));
    }
}
