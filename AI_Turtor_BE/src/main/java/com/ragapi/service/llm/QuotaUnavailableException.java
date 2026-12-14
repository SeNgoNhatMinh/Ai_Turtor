package com.ragapi.service.llm;

import java.util.List;

/**
 * No provider group has the per-minute quota for this call before its deadline; for a writer,
 * no reviewer group can take the mandatory review in time. Nothing was sent. The caller tells
 * the student the tutor is busy instead of writing an answer nobody can check.
 */
public class QuotaUnavailableException extends RuntimeException {

    private final String role;
    private final List<String> groups;

    public QuotaUnavailableException(String role, List<String> groups, String reason) {
        super("No quota for " + role + " before the deadline (" + reason + "): " + groups);
        this.role = role;
        this.groups = groups == null ? List.of() : List.copyOf(groups);
    }

    public String role() {
        return role;
    }

    public List<String> groups() {
        return groups;
    }
}
