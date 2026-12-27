package com.ragapi.administration.passwordreset;

import java.time.LocalDateTime;

public final class PasswordResetModels {

    private PasswordResetModels() {
    }

    public enum Status { PENDING, DONE, CLOSED }

    /** Sent from the login page, without signing in. */
    public record SubmitRequest(String account, String contact, String note) {
    }

    public record CloseRequest(String adminNote) {
    }

    /** The account the request points to, read fresh from users. */
    public record AccountSummary(
            String userId,
            String fullName,
            String email,
            String studentCode,
            String role,
            boolean locked,
            boolean deleted
    ) {
    }

    public record RequestView(
            String id,
            String account,
            String contact,
            String note,
            Status status,
            LocalDateTime createdAt,
            LocalDateTime lastSentAt,
            int sendCount,
            /** Null when no account matches what was typed. */
            AccountSummary user,
            /** True when the contact is the account's own email: the safe place to send a password. */
            boolean contactIsAccountEmail,
            LocalDateTime handledAt,
            String handledBy,
            String handledByName,
            String adminNote
    ) {
    }

    /** The temporary password is shown to the admin once and never stored in plain text. */
    public record ResetResult(RequestView request, String temporaryPassword) {
    }
}
