package com.ragapi.repository;

import com.ragapi.entity.StaffProfile;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface StaffProfileRepository extends MongoRepository<StaffProfile, String> {
}
