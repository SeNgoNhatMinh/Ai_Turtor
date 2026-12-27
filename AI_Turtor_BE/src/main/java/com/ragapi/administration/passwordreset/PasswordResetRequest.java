package com.ragapi.administration.passwordreset;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

/**
 * A "forgot password" request sent from the login page. Nobody is signed in when it is sent,
 * so the admin checks who it is before setting a temporary password.
 */
@Document(collection = "password_reset_requests")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PasswordResetRequest {

    @Id
    private String id;
    /** What the person typed: account email or student code. */
    private String account;
    /** users.id of the account found for {@link #account}; null when none was found. */
    private String userId;
    /** Email or phone number where the person asks to be reached. */
    private String contact;
    private String note;
    /** PENDING, DONE or CLOSED. */
    private String status;
    private LocalDateTime createdAt;
    /** Sending again while a request is pending updates that request instead of adding one. */
    private LocalDateTime lastSentAt;
    private int sendCount;
    private LocalDateTime handledAt;
    private String handledBy;
    /** Why the admin closed it without a reset, or a short note. */
    private String adminNote;
}
