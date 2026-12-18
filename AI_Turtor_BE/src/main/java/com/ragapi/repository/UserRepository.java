package com.ragapi.repository;

import com.ragapi.entity.User;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface UserRepository extends MongoRepository<User, String> {
    
    /**
     * Tìm user theo email
     */
    Optional<User> findByEmail(String email);
    Optional<User> findByEmailIgnoreCase(String email);
    Optional<User> findByGoogleSubject(String googleSubject);

    Optional<User> findByStudentCode(String studentCode);

    List<User> findByEmailIn(Collection<String> emails);

    List<User> findByStudentCodeIn(Collection<String> studentCodes);
    
    /**
     * Check xem email đã tồn tại hay chưa
     */
    boolean existsByEmail(String email);

    boolean existsByStudentCode(String studentCode);
    
    /**
     * Tìm user active theo email
     */
    Optional<User> findByEmailAndIsActiveTrue(String email);

    List<User> findByRoleIn(Collection<String> roles);

    List<User> findByRoleInAndIsActiveTrue(Collection<String> roles);
}






