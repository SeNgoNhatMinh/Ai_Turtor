package com.ragapi.administration.semester;

import com.ragapi.administration.common.CurrentActor;
import com.ragapi.administration.semester.SemesterModels.ClassAssignment;
import com.ragapi.administration.semester.SemesterModels.SemesterClass;
import com.ragapi.administration.semester.SemesterModels.SemesterRequest;
import com.ragapi.administration.semester.SemesterModels.SemesterView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** SecurityConfig limits /api/admin/** to ADMIN. */
@RestController
@RequestMapping("/api/admin/semesters")
@RequiredArgsConstructor
@Tag(name = "Admin semesters", description = "School terms and the classes in each term")
public class SemesterController {

    private final SemesterService service;

    @GetMapping
    @Operation(summary = "List terms, newest first, with the number of classes")
    public Map<String, List<SemesterView>> list() {
        return Map.of("semesters", service.list());
    }

    @PostMapping
    @Operation(summary = "Create a term; dates may not overlap another term")
    public SemesterView create(@RequestBody SemesterRequest request, Authentication authentication) {
        return service.create(request, CurrentActor.id(authentication));
    }

    @PutMapping("/{code}")
    @Operation(summary = "Edit the name and dates of a term (the code is fixed)")
    public SemesterView update(@PathVariable String code, @RequestBody SemesterRequest request,
                               Authentication authentication) {
        return service.update(code, request, CurrentActor.id(authentication));
    }

    @DeleteMapping("/{code}")
    @Operation(summary = "Delete a term that has no classes")
    public Map<String, Object> delete(@PathVariable String code) {
        service.delete(code);
        return Map.of("code", code, "deleted", true);
    }

    @GetMapping("/{code}/classes")
    @Operation(summary = "Classes in a term")
    public Map<String, List<SemesterClass>> classes(@PathVariable String code) {
        return Map.of("classes", service.classes(code));
    }

    @PutMapping("/{code}/classes")
    @Operation(summary = "Put classes in a term or take them out")
    public Map<String, List<SemesterClass>> assign(@PathVariable String code, @RequestBody ClassAssignment assignment) {
        return Map.of("classes", service.assign(code, assignment));
    }
}
