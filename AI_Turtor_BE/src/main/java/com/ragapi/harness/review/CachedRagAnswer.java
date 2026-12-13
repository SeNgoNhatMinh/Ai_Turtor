package com.ragapi.harness.review;

import com.ragapi.dto.CourseRagAnswer;

import java.util.Map;

/**
 * One answer in the shared Redis cache with what it was checked against, so a Redis hit is
 * validated like a MongoDB one: the cited materials unchanged and the content as checked.
 * {@code seniorReviewed}: a senior's content, whose hash is not checked (a correction changes it).
 */
public record CachedRagAnswer(CourseRagAnswer answer, Map<String, String> materialVersions, String contentHash,
                              boolean seniorReviewed) {
}
