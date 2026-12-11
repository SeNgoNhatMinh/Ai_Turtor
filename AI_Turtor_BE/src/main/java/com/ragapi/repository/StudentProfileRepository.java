package com.ragapi.repository;

import com.ragapi.entity.StudentProfile;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface StudentProfileRepository extends MongoRepository<StudentProfile, String> {
}
