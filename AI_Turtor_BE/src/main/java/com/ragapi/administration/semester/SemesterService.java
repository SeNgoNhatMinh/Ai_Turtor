package com.ragapi.administration.semester;

import com.ragapi.administration.common.AdminConflictException;
import com.ragapi.administration.common.PeopleDirectory;
import com.ragapi.administration.common.Text;
import com.ragapi.administration.semester.SemesterModels.ClassAssignment;
import com.ragapi.administration.semester.SemesterModels.ClassRef;
import com.ragapi.administration.semester.SemesterModels.SemesterClass;
import com.ragapi.administration.semester.SemesterModels.SemesterRequest;
import com.ragapi.administration.semester.SemesterModels.SemesterView;
import com.ragapi.administration.semester.SemesterModels.Status;
import com.ragapi.entity.ClassSection;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class SemesterService {

    static final Pattern CODE = Pattern.compile("[A-Z0-9][A-Z0-9_-]{1,29}");
    static final int MAX_DAYS = 366;
    static final int MAX_CLASSES_PER_CALL = 500;
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final String CLASSES = "class_sections";

    private final SemesterRepository repository;
    private final MongoTemplate mongoTemplate;
    private final PeopleDirectory people;
    private final Clock clock;

    public List<SemesterView> list() {
        List<Semester> semesters = repository.findAll();
        Map<String, Long> counts = classCounts();
        Map<String, String> names = people.names(semesters.stream()
                .flatMap(s -> Stream.of(s.getCreatedBy(), s.getUpdatedBy()))
                .toList());
        return semesters.stream()
                .sorted(Comparator.comparing(Semester::getStartedAt,
                        Comparator.nullsLast(Comparator.<LocalDateTime>reverseOrder())))
                .map(s -> view(s, counts.getOrDefault(s.getSemesterCode(), 0L), names))
                .toList();
    }

    public SemesterView get(String code) {
        Semester semester = find(code);
        Map<String, String> names = people.names(java.util.Arrays.asList(semester.getCreatedBy(), semester.getUpdatedBy()));
        return view(semester, countClasses(semester.getSemesterCode()), names);
    }

    public SemesterView create(SemesterRequest request, String actorId) {
        if (request == null) throw new IllegalArgumentException("Thiếu dữ liệu học kỳ.");
        String code = Text.upper(Text.required(request.code(), "Mã học kỳ", 30));
        if (!CODE.matcher(code).matches()) {
            throw new IllegalArgumentException(
                    "Mã học kỳ chỉ gồm chữ in hoa, số, dấu - hoặc _, từ 2 đến 30 ký tự (ví dụ FA26).");
        }
        Semester same = repository.findByCodeAnyCase(code).orElse(null);
        if (same != null) {
            throw new AdminConflictException("Mã học kỳ " + same.getSemesterCode() + " đã tồn tại.");
        }
        String name = Text.required(request.name(), "Tên học kỳ", 100);
        checkDates(request.startDate(), request.endDate(), null);
        LocalDateTime now = LocalDateTime.now(clock);
        Semester saved = repository.save(Semester.builder()
                .id(UUID.randomUUID().toString())
                .semesterCode(code)
                .name(name)
                .startedAt(request.startDate().atStartOfDay())
                .endedAt(request.endDate().atStartOfDay())
                .createdAt(now)
                .createdBy(actorId)
                .updatedAt(now)
                .updatedBy(actorId)
                .build());
        return get(saved.getSemesterCode());
    }

    public SemesterView update(String code, SemesterRequest request, String actorId) {
        if (request == null) throw new IllegalArgumentException("Thiếu dữ liệu học kỳ.");
        Semester semester = find(code);
        if (request.code() != null && !request.code().isBlank()
                && !request.code().strip().equalsIgnoreCase(semester.getSemesterCode())) {
            throw new IllegalArgumentException("Không đổi được mã học kỳ vì các lớp đang dùng mã này.");
        }
        semester.setName(Text.required(request.name(), "Tên học kỳ", 100));
        checkDates(request.startDate(), request.endDate(), semester.getId());
        semester.setStartedAt(request.startDate().atStartOfDay());
        semester.setEndedAt(request.endDate().atStartOfDay());
        semester.setUpdatedAt(LocalDateTime.now(clock));
        semester.setUpdatedBy(actorId);
        repository.save(semester);
        return get(semester.getSemesterCode());
    }

    public void delete(String code) {
        Semester semester = find(code);
        long classes = countClasses(semester.getSemesterCode());
        if (classes > 0) {
            throw new AdminConflictException("Học kỳ " + semester.getSemesterCode() + " đang có " + classes
                    + " lớp. Hãy bỏ các lớp khỏi học kỳ trước khi xóa.");
        }
        repository.delete(semester);
    }

    public List<SemesterClass> classes(String code) {
        Semester semester = find(code);
        Query query = new Query(Criteria.where("semesterId").is(semester.getSemesterCode()));
        return mongoTemplate.find(query, ClassSection.class).stream()
                .sorted(Comparator.comparing(ClassSection::getCourseId, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(ClassSection::getClassId, Comparator.nullsLast(Comparator.naturalOrder())))
                .map(SemesterService::toClass)
                .toList();
    }

    /** Puts classes in the term (moving them from another term) and takes classes out of it. */
    public List<SemesterClass> assign(String code, ClassAssignment assignment) {
        Semester semester = find(code);
        String semesterCode = semester.getSemesterCode();
        List<ClassRef> add = assignment == null || assignment.add() == null ? List.of() : assignment.add();
        List<ClassRef> remove = assignment == null || assignment.remove() == null ? List.of() : assignment.remove();
        if (add.isEmpty() && remove.isEmpty()) {
            throw new IllegalArgumentException("Chọn ít nhất một lớp.");
        }
        if (add.size() + remove.size() > MAX_CLASSES_PER_CALL) {
            throw new IllegalArgumentException("Mỗi lần chỉ gán tối đa " + MAX_CLASSES_PER_CALL + " lớp.");
        }
        List<String> missing = new ArrayList<>();
        for (ClassRef ref : add) {
            if (!exists(ref)) missing.add(label(ref));
        }
        if (!missing.isEmpty()) {
            throw new NoSuchElementException("Không tìm thấy lớp: " + String.join(", ", missing));
        }
        LocalDateTime now = LocalDateTime.now(clock);
        for (ClassRef ref : add) {
            mongoTemplate.updateFirst(classQuery(ref),
                    new Update().set("semesterId", semesterCode).set("updatedAt", now), ClassSection.class);
        }
        for (ClassRef ref : remove) {
            Query query = classQuery(ref).addCriteria(Criteria.where("semesterId").is(semesterCode));
            mongoTemplate.updateFirst(query, new Update().unset("semesterId").set("updatedAt", now), ClassSection.class);
        }
        return classes(semesterCode);
    }

    public Status status(Semester semester) {
        LocalDate today = LocalDate.now(clock.withZone(com.ragapi.administration.common.AdministrationConfig.SCHOOL_ZONE));
        LocalDate start = day(semester.getStartedAt());
        LocalDate end = day(semester.getEndedAt());
        // Old terms saved without dates: say so instead of guessing that they are running.
        if (start == null || end == null) return Status.NO_DATES;
        if (today.isBefore(start)) return Status.UPCOMING;
        if (today.isAfter(end)) return Status.ENDED;
        return Status.ONGOING;
    }

    private void checkDates(LocalDate start, LocalDate end, String selfId) {
        if (start == null || end == null) {
            throw new IllegalArgumentException("Chọn ngày bắt đầu và ngày kết thúc.");
        }
        if (!end.isAfter(start)) {
            throw new IllegalArgumentException("Ngày kết thúc phải sau ngày bắt đầu.");
        }
        if (ChronoUnit.DAYS.between(start, end) > MAX_DAYS) {
            throw new IllegalArgumentException("Một học kỳ dài tối đa " + MAX_DAYS + " ngày.");
        }
        for (Semester other : repository.findAll()) {
            if (other.getId().equals(selfId)) continue;
            LocalDate otherStart = day(other.getStartedAt());
            LocalDate otherEnd = day(other.getEndedAt());
            if (otherStart == null || otherEnd == null) continue;
            boolean overlaps = !start.isAfter(otherEnd) && !end.isBefore(otherStart);
            if (overlaps) {
                throw new AdminConflictException("Trùng thời gian với học kỳ " + other.getSemesterCode()
                        + " (" + otherStart.format(DAY) + " - " + otherEnd.format(DAY) + ").");
            }
        }
    }

    private Semester find(String code) {
        // Old terms may have a lower-case code (Fall26): they must stay editable and deletable.
        return repository.findByCodeAnyCase(Text.trim(code))
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy học kỳ " + code + "."));
    }

    private boolean exists(ClassRef ref) {
        return ref != null && ref.courseId() != null && ref.classId() != null
                && mongoTemplate.exists(classQuery(ref), ClassSection.class);
    }

    private static Query classQuery(ClassRef ref) {
        return new Query(Criteria.where("courseId").is(ref.courseId()).and("classId").is(ref.classId()));
    }

    private static String label(ClassRef ref) {
        return ref == null ? "?" : ref.courseId() + "/" + ref.classId();
    }

    private long countClasses(String code) {
        return mongoTemplate.count(new Query(Criteria.where("semesterId").is(code)), CLASSES);
    }

    private Map<String, Long> classCounts() {
        Aggregation aggregation = Aggregation.newAggregation(
                Aggregation.match(Criteria.where("semesterId").ne(null)),
                Aggregation.group("semesterId").count().as("count"));
        Map<String, Long> counts = new HashMap<>();
        for (Document row : mongoTemplate.aggregate(aggregation, CLASSES, Document.class)) {
            Object key = row.get("_id");
            Object count = row.get("count");
            if (key != null && count instanceof Number number) counts.put(key.toString(), number.longValue());
        }
        return counts;
    }

    private SemesterView view(Semester s, long classCount, Map<String, String> names) {
        return new SemesterView(
                s.getId(),
                s.getSemesterCode(),
                s.getName(),
                day(s.getStartedAt()),
                day(s.getEndedAt()),
                status(s),
                classCount,
                s.getCreatedAt(),
                s.getCreatedBy(),
                PeopleDirectory.nameOf(names, s.getCreatedBy()),
                s.getUpdatedAt(),
                s.getUpdatedBy(),
                PeopleDirectory.nameOf(names, s.getUpdatedBy()));
    }

    private static SemesterClass toClass(ClassSection section) {
        return new SemesterClass(section.getCourseId(), section.getCourseName(), section.getClassId(),
                section.getTeacherId(), section.getTeacherName(), section.getStatus(), section.getSemesterId());
    }

    private static LocalDate day(LocalDateTime value) {
        return value == null ? null : value.toLocalDate();
    }
}
