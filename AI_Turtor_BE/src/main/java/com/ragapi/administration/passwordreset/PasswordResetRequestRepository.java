package com.ragapi.administration.passwordreset;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface PasswordResetRequestRepository extends MongoRepository<PasswordResetRequest, String> {

    Optional<PasswordResetRequest> findFirstByUserIdAndStatus(String userId, String status);

    Optional<PasswordResetRequest> findFirstByUserIdIsNullAndAccountAndStatus(String account, String status);

    long countByStatus(String status);

    List<PasswordResetRequest> findByStatus(String status);
}
