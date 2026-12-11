package com.ragapi.service.chat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import static org.assertj.core.api.Assertions.assertThat;

/** The answer pipeline records its trace under the id the request was bound to, for every caller. */
class ChatGenerationGateTraceTest {

    private final ChatGenerationGate gate = new ChatGenerationGate();

    @AfterEach
    void clearMdc() {
        MDC.remove("aiTraceId");
    }

    @Test
    void aRequestWithoutAStudentIsStillTracedUnderItsIdButCannotBeStopped() {
        gate.bind("trace-teacher", null);

        assertThat(MDC.get("aiTraceId")).isEqualTo("trace-teacher");
        assertThat(gate.cancel("trace-teacher", null)).isFalse();

        gate.release("trace-teacher");
        assertThat(MDC.get("aiTraceId")).isNull();
    }

    @Test
    void aStudentRequestIsTracedUnderItsId() {
        gate.bind("trace-student", "student-1");

        assertThat(MDC.get("aiTraceId")).isEqualTo("trace-student");

        gate.release("trace-student");
        assertThat(MDC.get("aiTraceId")).isNull();
    }
}
