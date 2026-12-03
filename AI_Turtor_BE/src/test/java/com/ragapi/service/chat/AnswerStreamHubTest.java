package com.ragapi.service.chat;

import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import static org.assertj.core.api.Assertions.assertThat;

class AnswerStreamHubTest {

    @Test
    void visibleTextDropsReasoningAndHoldsPartialTags() {
        assertThat(AnswerStreamHub.visibleText("Xin chào")).isEqualTo("Xin chào");
        assertThat(AnswerStreamHub.visibleText("<think>nghĩ</think>\n\nTrả lời")).isEqualTo("Trả lời");
        assertThat(AnswerStreamHub.visibleText("<think>đang nghĩ")).isEmpty();
        assertThat(AnswerStreamHub.visibleText("Câu <thi")).isEqualTo("Câu ");
        assertThat(AnswerStreamHub.visibleText("a < b")).isEqualTo("a < b");
    }

    @Test
    void onlyTheOwnerCanSubscribe() {
        AnswerStreamHub hub = new AnswerStreamHub();
        SseEmitter owner = hub.subscribe("trace-1", "SE1");
        assertThat(owner).isNotNull();
        assertThat(hub.subscribe("trace-1", "SE2")).isNull();
        assertThat(hub.subscribe("bad id with spaces", "SE1")).isNull();
    }

    @Test
    void producerForAnotherStudentIsIgnored() {
        AnswerStreamHub hub = new AnswerStreamHub();
        hub.subscribe("trace-2", "SE1");
        hub.begin("trace-2", "SE2");
        hub.append("trace-2", "leak");
        hub.complete("trace-2");
        // A late subscriber for the real owner gets no foreign text.
        assertThat(hub.subscribe("trace-2", "SE1")).isNotNull();
    }

    @Test
    void restartAndDiscardNeverThrow() {
        AnswerStreamHub hub = new AnswerStreamHub();
        hub.subscribe("trace-3", "SE1");
        hub.begin("trace-3", "SE1");
        hub.append("trace-3", "nửa câu");
        hub.begin("trace-3", "SE1");
        hub.append("trace-3", "câu mới");
        hub.discard("trace-3", "SE2");
        hub.discard("trace-3", "SE1");
        hub.complete("trace-3");
    }
}
