package com.ragapi.harness.entity;

import com.ragapi.harness.HarnessCollections;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Document(collection = HarnessCollections.CHAPTER_OUTLINES)
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CourseChapterOutline {
    @Id
    private String id;
    private String courseId;
    /** Stable key for matching Gold Q&A and coverage (slug). */
    private String chapterKey;
    private String title;
    /** SUGGESTED, CONFIRMED, IGNORED */
    private String status;
    /** For IGNORED: MENTOR (kept hidden) or SYSTEM (shown again when the chapter is detected again). */
    private String ignoredBy;
    /** HEADING, PDF_BOOKMARK, TEXT_HEADING, MATERIAL_TITLE, CATEGORY, MANUAL */
    private String detectedFrom;
    @Builder.Default
    private List<String> sourceMaterialIds = new ArrayList<>();
    private Integer tocLevel;
    private Integer pageStart;
    private Integer pageEnd;
    private Integer chunkCount;
    private Long approxChars;
    /** Lesson text already cut to the mentor limit, so a click does not rescan the book. */
    private String mentorExcerpt;
    /** Short Vietnamese lesson name shown to students ("Dùng JSP để hiển thị nội dung"). */
    private String studentTitle;
    /** The {@link #title} that {@link #studentTitle} was written for; a changed title needs a new name. */
    private String studentTitleSource;
    /** Naming style of {@link #studentTitle}; an older style is written again. */
    private Integer studentTitleStyle;
    private String confirmedBy;
    private LocalDateTime confirmedAt;
    private LocalDateTime updatedAt;
}
