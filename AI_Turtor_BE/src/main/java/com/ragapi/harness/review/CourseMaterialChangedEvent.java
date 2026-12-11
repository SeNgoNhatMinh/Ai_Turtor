package com.ragapi.harness.review;

/**
 * A course material was indexed (uploaded, edited or re-indexed) or deleted. Cached answers of the
 * course that may rely on it must not be reused as checked: the answer cache listens for this.
 */
public record CourseMaterialChangedEvent(String courseId, String materialId, String change) {

    public static final String INDEXED = "INDEXED";
    public static final String DELETED = "DELETED";
}
