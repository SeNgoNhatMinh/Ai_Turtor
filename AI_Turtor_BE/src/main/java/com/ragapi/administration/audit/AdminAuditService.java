package com.ragapi.administration.audit;

import com.ragapi.administration.common.Text;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class AdminAuditService {

    static final int MAX_PAGE_SIZE = 2000;
    private static final List<String> ACTIONS = List.of("CREATE", "UPDATE", "DELETE");

    private final MongoTemplate mongoTemplate;

    public record Filter(LocalDate from, LocalDate to, String actorId, String targetType, String action,
                         Boolean success, String q) {
    }

    public record Page(List<AdminAuditLog> items, long total, int page, int size) {
    }

    public record Actor(String actorId, String actorName, String actorEmail, long count) {
    }

    public Page search(Filter filter, int page, int size) {
        if (page < 0) throw new IllegalArgumentException("Trang không hợp lệ.");
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("Số dòng mỗi trang từ 1 đến " + MAX_PAGE_SIZE + ".");
        }
        Query query = new Query(criteria(filter));
        long total = mongoTemplate.count(query, AdminAuditLog.class);
        query.with(Sort.by(Sort.Direction.DESC, "at")).skip((long) page * size).limit(size);
        return new Page(mongoTemplate.find(query, AdminAuditLog.class), total, page, size);
    }

    /** Admins who appear in the log, for the filter list. */
    public List<Actor> actors() {
        Aggregation aggregation = Aggregation.newAggregation(
                Aggregation.sort(Sort.Direction.DESC, "at"),
                Aggregation.group("actorId")
                        .first("actorName").as("actorName")
                        .first("actorEmail").as("actorEmail")
                        .count().as("count"),
                Aggregation.sort(Sort.Direction.DESC, "count"));
        List<Actor> actors = new ArrayList<>();
        for (Document row : mongoTemplate.aggregate(aggregation, AdminAuditLog.class, Document.class)) {
            Object count = row.get("count");
            actors.add(new Actor(String.valueOf(row.get("_id")), row.getString("actorName"),
                    row.getString("actorEmail"), count instanceof Number n ? n.longValue() : 0));
        }
        return actors;
    }

    static Criteria criteria(Filter filter) {
        List<Criteria> parts = new ArrayList<>();
        if (filter.from() != null && filter.to() != null && filter.to().isBefore(filter.from())) {
            throw new IllegalArgumentException("Ngày kết thúc phải từ ngày bắt đầu trở đi.");
        }
        if (filter.from() != null) parts.add(Criteria.where("at").gte(filter.from().atStartOfDay()));
        if (filter.to() != null) parts.add(Criteria.where("at").lt(filter.to().plusDays(1).atStartOfDay()));
        String actorId = Text.trim(filter.actorId());
        if (actorId != null) parts.add(Criteria.where("actorId").is(actorId));
        String targetType = Text.trim(filter.targetType());
        if (targetType != null) {
            boolean known = Arrays.stream(AuditCatalog.TargetType.values()).anyMatch(t -> t.name().equals(targetType));
            if (!known) throw new IllegalArgumentException("Loại đối tượng không hợp lệ.");
            parts.add(Criteria.where("targetType").is(targetType));
        }
        String action = Text.trim(filter.action());
        if (action != null) {
            if (!ACTIONS.contains(action)) throw new IllegalArgumentException("Loại thao tác không hợp lệ.");
            parts.add(Criteria.where("action").is(action));
        }
        if (filter.success() != null) parts.add(Criteria.where("success").is(filter.success()));
        String q = Text.trim(filter.q());
        if (q != null) {
            Text.maxLength(q, "Từ khóa", 100);
            Pattern pattern = Pattern.compile(Pattern.quote(q), Pattern.CASE_INSENSITIVE);
            parts.add(new Criteria().orOperator(
                    Criteria.where("label").regex(pattern),
                    Criteria.where("targetId").regex(pattern),
                    Criteria.where("targetName").regex(pattern),
                    Criteria.where("actorName").regex(pattern),
                    Criteria.where("actorEmail").regex(pattern),
                    Criteria.where("path").regex(pattern)));
        }
        return parts.isEmpty() ? new Criteria() : new Criteria().andOperator(parts.toArray(Criteria[]::new));
    }

    static Map<String, Object> asMap(Page page) {
        return Map.of("items", page.items(), "total", page.total(), "page", page.page(), "size", page.size());
    }

}
