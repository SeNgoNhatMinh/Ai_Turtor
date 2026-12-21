package com.ragapi.administration.audit;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Read only. SecurityConfig limits /api/admin/** to ADMIN. */
@RestController
@RequestMapping("/api/admin/audit-logs")
@RequiredArgsConstructor
@Tag(name = "Admin audit log", description = "Changes admins made, newest first")
public class AdminAuditController {

    private final AdminAuditService service;

    @GetMapping
    @Operation(summary = "Search the audit log")
    public Map<String, Object> search(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String actorId,
            @RequestParam(required = false) String targetType,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) Boolean success,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        var filter = new AdminAuditService.Filter(from, to, actorId, targetType, action, success, q);
        return AdminAuditService.asMap(service.search(filter, page, size));
    }

    @GetMapping("/actors")
    @Operation(summary = "Admins who appear in the log")
    public Map<String, List<AdminAuditService.Actor>> actors() {
        return Map.of("actors", service.actors());
    }
}
