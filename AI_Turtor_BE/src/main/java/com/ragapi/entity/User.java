package com.ragapi.entity;
import com.ragapi.harness.aiworker.AiWorkerResult.Status;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import java.time.LocalDateTime;

/**
 * User - Người dùng bình thường (không phải mentor)
 * Login/Register bằng email + password
 */
@Document(collection = "users")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class User {
    
    @Id
    private String id;  // MongoDB ID - dùng làm userId
    
    // Authentication
    private String email;  // Unique
    @JsonIgnore
    @Indexed(unique = true, sparse = true)
    private String googleSubject; // Stable Google sub; never use email as the identity key.
    @JsonIgnore
    private String password;  // Hashed password
    private String phone;  // Optional
    @Indexed(unique = true, sparse = true)
    private String studentCode;
    
    // User Info
    private String fullName;
    private String avatarUrl;
    private String role;  // "STUDENT", "TEACHER", "SENIOR_MENTOR", "ADMIN"
    
    // Status
    private Boolean isActive;
    private Boolean isEmailVerified;
    private LocalDateTime emailVerifiedAt;
    
    // Metadata
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime lastLoginAt;

    /**
     * Account deletion is a tombstone, not a physical Mongo delete. Keeping the
     * stable id prevents enrollments, grades, submissions and teaching history
     * from becoming orphaned while the credentials and PII are revoked.
     */
    private LocalDateTime deletedAt;
    private String deletedBy;
    private String deletionReason;
    
    // Additional
    private String bio;
    private String address;
    private String city;
}





