package com.ragapi.harness.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "ai_worker_trace_events")
public class AiWorkerTraceEvent {
    @Id
    private String id;
    private String traceId;
    private String workerId;
    private String workerName;
    private String stage;
    private String status;
    private String model;
    private Long durationMs;
    private String detail;
    private String outputPreview;
    /** Full generated text (redacted, capped) for the admin trace detail; older events only have the preview. */
    private String output;
    /** True when {@link #output} was cut at the storage cap. */
    private Boolean outputTruncated;
    private LocalDateTime createdAt;
}