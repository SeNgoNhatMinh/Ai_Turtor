package com.ragapi.administration.accounts;

import com.ragapi.administration.common.PeopleDirectory;
import com.ragapi.administration.common.Text;
import com.ragapi.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Deleted accounts. Deleting removes the name, email and password for good (see
 * AdminDashboardService.deleteUser), so this list is history only: it cannot bring an account back.
 */
@Service
@RequiredArgsConstructor
public class DeletedAccountsService {

    static final int LIMIT = 1000;
    static final String NO_REASON = "ADMIN_ACCOUNT_DELETION";
    private static final Set<String> ROLES = Set.of("STUDENT", "TEACHER", "SENIOR_MENTOR", "ADMIN");

    private final MongoTemplate mongoTemplate;
    private final PeopleDirectory people;

    public record DeletedAccount(String userId, String code, String role, LocalDateTime createdAt,
                                 LocalDateTime deletedAt, String deletedBy, String deletedByName, String reason) {
    }

    public List<DeletedAccount> list(String q, String role) {
        List<Criteria> parts = new ArrayList<>();
        parts.add(Criteria.where("deletedAt").ne(null));
        String wantedRole = Text.upper(Text.trim(role));
        if (wantedRole != null) {
            if (!ROLES.contains(wantedRole)) throw new IllegalArgumentException("Vai trò không hợp lệ.");
            parts.add(Criteria.where("role").in("TEACHER".equals(wantedRole) ? List.of("TEACHER", "MENTOR") : List.of(wantedRole)));
        }
        String search = Text.trim(q);
        if (search != null) {
            Text.maxLength(search, "Từ khóa", 100);
            Pattern pattern = Pattern.compile(Pattern.quote(search), Pattern.CASE_INSENSITIVE);
            parts.add(new Criteria().orOperator(
                    Criteria.where("studentCode").regex(pattern),
                    Criteria.where("_id").regex(pattern),
                    Criteria.where("deletionReason").regex(pattern)));
        }
        Query query = new Query(new Criteria().andOperator(parts.toArray(Criteria[]::new))).with(Sort.by(Sort.Direction.DESC, "deletedAt")).limit(LIMIT);
        query.fields().include("studentCode").include("role").include("createdAt").include("deletedAt")
                .include("deletedBy").include("deletionReason");
        List<User> users = mongoTemplate.find(query, User.class);
        Map<String, String> names = people.names(users.stream().map(User::getDeletedBy).toList());
        return users.stream().map(user -> new DeletedAccount(
                user.getId(),
                user.getStudentCode(),
                "MENTOR".equals(user.getRole()) ? "TEACHER" : user.getRole(),
                user.getCreatedAt(),
                user.getDeletedAt(),
                user.getDeletedBy(),
                PeopleDirectory.nameOf(names, user.getDeletedBy()),
                NO_REASON.equals(user.getDeletionReason()) ? null : user.getDeletionReason()
        )).toList();
    }
}
