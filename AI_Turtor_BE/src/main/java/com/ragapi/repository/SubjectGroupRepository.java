package com.ragapi.repository;

import com.ragapi.entity.SubjectGroup;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface SubjectGroupRepository extends MongoRepository<SubjectGroup, String> {

    Optional<SubjectGroup> findByCode(String code);

    List<SubjectGroup> findAllByOrderByCodeAsc();
}
