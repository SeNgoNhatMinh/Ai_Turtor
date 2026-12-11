package com.ragapi.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/** Body of POST and PUT /api/subject-groups. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SubjectGroupRequest {
    private String code;
    private String name;
    private String description;
    @Builder.Default
    private List<String> courseIds = new ArrayList<>();
}
