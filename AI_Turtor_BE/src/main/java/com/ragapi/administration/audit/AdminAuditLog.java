package com.ragapi.administration.audit;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

/**
 * One change an admin made through the API (create, edit, delete). Request bodies are never
 * stored, so passwords and file contents do not end up here.
 */
@Document(collection = "admin_audit_logs")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminAuditLog {

    @Id
    private String id;
    private LocalDateTime at;
    private String actorId;
    private String actorName;
    private String actorEmail;
    /** CREATE, UPDATE or DELETE. */
    private String action;
    /** ACCOUNT, COURSE, CLASS, ... see AuditCatalog.TargetType. */
    private String targetType;
    /** What was done, in Vietnamese, e.g. "Xóa tài khoản". */
    private String label;
    private String targetId;
    /** Name of the account the action was about, read before the action ran. */
    private String targetName;
    private String method;
    private String path;
    private String query;
    private int statusCode;
    private boolean success;
}
