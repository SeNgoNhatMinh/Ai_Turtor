package com.ragapi.service.llm;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;

/** Writes one structured line per model call: {@code llm_call {...}}. */
@Slf4j
public final class LlmCallTelemetry {

    private static final ObjectMapper JSON = new ObjectMapper();

    private LlmCallTelemetry() {
    }

    public static String format(LlmCallTrace trace) {
        try {
            return JSON.writeValueAsString(trace);
        } catch (JsonProcessingException impossible) {
            return "{\"operation\":\"" + (trace == null ? "" : trace.operation()) + "\",\"outcome\":\"unformatted\"}";
        }
    }

    public static void log(LlmCallTrace trace) {
        if (trace == null) {
            return;
        }
        try {
            log.info("llm_call {}", format(trace));
        } catch (RuntimeException failed) {
            // Telemetry never costs the student the answer.
        }
    }
}
