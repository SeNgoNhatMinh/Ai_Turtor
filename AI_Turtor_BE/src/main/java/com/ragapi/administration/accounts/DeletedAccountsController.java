package com.ragapi.administration.accounts;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor
@Tag(name = "Admin deleted accounts", description = "History of deleted accounts (read only)")
public class DeletedAccountsController {

    private final DeletedAccountsService service;

    @GetMapping("/api/admin/deleted-accounts")
    @Operation(summary = "Deleted accounts, newest first: code, role, who deleted it, when and why")
    public Map<String, Object> list(@RequestParam(required = false) String q,
                                    @RequestParam(required = false) String role) {
        List<DeletedAccountsService.DeletedAccount> accounts = service.list(q, role);
        return Map.of("accounts", accounts, "limit", DeletedAccountsService.LIMIT);
    }
}
