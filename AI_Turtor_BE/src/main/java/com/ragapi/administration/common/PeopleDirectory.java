package com.ragapi.administration.common;

import com.ragapi.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/** Display names for user ids stored in createdBy / updatedBy / deletedBy fields. */
@Component
@RequiredArgsConstructor
public class PeopleDirectory {

    private final MongoTemplate mongoTemplate;

    /** Name for an id; null when the id is empty or unknown (old rows have no createdBy). */
    public static String nameOf(Map<String, String> names, String userId) {
        return userId == null || names == null ? null : names.get(userId);
    }

    public Map<String, String> names(Collection<String> userIds) {
        Set<String> ids = userIds == null ? Set.of() : userIds.stream()
                .filter(Objects::nonNull)
                .filter(id -> !id.isBlank())
                .collect(Collectors.toSet());
        if (ids.isEmpty()) return new HashMap<>();
        Query query = new Query(Criteria.where("_id").in(ids));
        query.fields().include("fullName").include("email");
        Map<String, String> names = new HashMap<>();
        for (User user : mongoTemplate.find(query, User.class)) {
            String name = user.getFullName() != null && !user.getFullName().isBlank()
                    ? user.getFullName()
                    : user.getEmail();
            if (name != null) names.put(user.getId(), name);
        }
        return names;
    }
}
