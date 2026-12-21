package com.ragapi.administration.semester;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface SemesterRepository extends MongoRepository<Semester, String> {

    /** Old data has no unique index, so read a list and take the first match. */
    List<Semester> findBySemesterCode(String semesterCode);

    default Optional<Semester> findByCode(String semesterCode) {
        if (semesterCode == null) return Optional.empty();
        return findBySemesterCode(semesterCode).stream().findFirst();
    }

    /** Case-insensitive match, so a new code cannot shadow an old one written in lower case (Fall26). */
    List<Semester> findBySemesterCodeIgnoreCase(String semesterCode);

    /** The exact code first, then the same code in another case. */
    default Optional<Semester> findByCodeAnyCase(String semesterCode) {
        if (semesterCode == null) return Optional.empty();
        Optional<Semester> exact = findByCode(semesterCode);
        return exact.isPresent() ? exact : findBySemesterCodeIgnoreCase(semesterCode).stream().findFirst();
    }

    default boolean existsByCode(String semesterCode) {
        return findByCode(semesterCode).isPresent();
    }
}
