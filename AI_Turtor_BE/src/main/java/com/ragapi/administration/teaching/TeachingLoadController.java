package com.ragapi.administration.teaching;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@Tag(name = "Admin teaching load", description = "Classes and students per teacher; classes with no usable teacher")
public class TeachingLoadController {

    private final TeachingLoadService service;

    @GetMapping("/api/admin/teaching-load")
    @Operation(summary = "Teaching load; semester = a term code, NONE for classes in no term, empty for all")
    public TeachingLoadService.TeachingLoad load(
            @RequestParam(required = false) String semester,
            @RequestParam(defaultValue = "false") boolean includeClosed) {
        return service.load(semester, includeClosed);
    }
}
