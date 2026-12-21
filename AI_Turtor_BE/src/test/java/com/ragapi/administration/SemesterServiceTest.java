package com.ragapi.administration;

import com.ragapi.administration.common.AdminConflictException;
import com.ragapi.administration.common.PeopleDirectory;
import com.ragapi.administration.semester.Semester;
import com.ragapi.administration.semester.SemesterModels.ClassAssignment;
import com.ragapi.administration.semester.SemesterModels.ClassRef;
import com.ragapi.administration.semester.SemesterModels.SemesterRequest;
import com.ragapi.administration.semester.SemesterModels.Status;
import com.ragapi.administration.semester.SemesterRepository;
import com.ragapi.administration.semester.SemesterService;
import com.ragapi.entity.ClassSection;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SemesterServiceTest {

    private final SemesterRepository repository = mock(SemesterRepository.class);
    private final MongoTemplate mongo = mock(MongoTemplate.class);
    private final PeopleDirectory people = mock(PeopleDirectory.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-21T03:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));
    private final List<Semester> stored = new ArrayList<>();
    private SemesterService service;

    @BeforeEach
    void setUp() {
        service = new SemesterService(repository, mongo, people, clock);
        when(repository.findAll()).thenReturn(stored);
        when(repository.findBySemesterCode(anyString())).thenAnswer(inv -> stored.stream()
                .filter(s -> s.getSemesterCode().equals(inv.getArgument(0))).toList());
        when(repository.findByCode(anyString())).thenCallRealMethod();
        when(repository.existsByCode(anyString())).thenCallRealMethod();
        when(repository.findByCodeAnyCase(anyString())).thenCallRealMethod();
        when(repository.findBySemesterCodeIgnoreCase(anyString())).thenAnswer(inv -> stored.stream()
                .filter(s -> s.getSemesterCode().equalsIgnoreCase(inv.getArgument(0))).toList());
        when(repository.save(any())).thenAnswer(inv -> {
            Semester semester = inv.getArgument(0);
            stored.removeIf(s -> s.getId().equals(semester.getId()));
            stored.add(semester);
            return semester;
        });
        when(people.names(any())).thenReturn(Map.of("admin-1", "Admin"));
        stored.add(term("SU26", "2026-05-04", "2026-08-30"));
    }

    private static Semester term(String code, String start, String end) {
        return Semester.builder().id("id-" + code).semesterCode(code).name(code)
                .startedAt(LocalDate.parse(start).atStartOfDay()).endedAt(LocalDate.parse(end).atStartOfDay()).build();
    }

    private static SemesterRequest request(String code, String start, String end) {
        return new SemesterRequest(code, "Fall 2026", LocalDate.parse(start), LocalDate.parse(end));
    }

    @Test
    void createsATermWithAnUpperCaseCodeAndWhoMadeIt() {
        var view = service.create(request(" fa26 ", "2026-09-07", "2026-12-27"), "admin-1");
        assertThat(view.code()).isEqualTo("FA26");
        assertThat(view.status()).isEqualTo(Status.ONGOING);
        assertThat(view.createdByName()).isEqualTo("Admin");
        assertThat(view.startDate()).isEqualTo(LocalDate.parse("2026-09-07"));
    }

    @Test
    void rejectsBadCodesDatesAndOverlaps() {
        assertThatThrownBy(() -> service.create(request("F", "2026-09-07", "2026-12-27"), "a"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Mã học kỳ");
        assertThatThrownBy(() -> service.create(request("FA 26", "2026-09-07", "2026-12-27"), "a"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.create(request("SU26", "2027-01-04", "2027-04-27"), "a"))
                .isInstanceOf(AdminConflictException.class).hasMessageContaining("đã tồn tại");
        assertThatThrownBy(() -> service.create(request("FA26", "2026-12-27", "2026-12-27"), "a"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("sau ngày bắt đầu");
        assertThatThrownBy(() -> service.create(request("FA26", "2026-09-01", "2027-09-30"), "a"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("366");
        assertThatThrownBy(() -> service.create(request("FA26", "2026-08-30", "2026-12-27"), "a"))
                .isInstanceOf(AdminConflictException.class).hasMessageContaining("SU26 (04/05/2026 - 30/08/2026)");
        assertThatThrownBy(() -> service.create(new SemesterRequest("FA26", " ", LocalDate.now(), LocalDate.now()), "a"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Tên học kỳ");
    }

    @Test
    void editKeepsTheCodeAndMayMoveItsOwnDates() {
        var view = service.update("su26", new SemesterRequest("SU26", "Summer", LocalDate.parse("2026-05-01"),
                LocalDate.parse("2026-08-31")), "admin-1");
        assertThat(view.name()).isEqualTo("Summer");
        assertThat(view.status()).isEqualTo(Status.ENDED);
        assertThatThrownBy(() -> service.update("SU26", request("SU27", "2026-05-01", "2026-08-31"), "a"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Không đổi được mã");
        assertThatThrownBy(() -> service.update("XX", request("XX", "2026-05-01", "2026-08-31"), "a"))
                .isInstanceOf(NoSuchElementException.class);
    }

    @Test
    void anOldLowerCaseTermWithoutDatesCanBeFixedAndIsNotShadowed() {
        Semester old = Semester.builder().id("id-old").semesterCode("Fall26").name("Fall26").build();
        stored.add(old);
        assertThatThrownBy(() -> service.create(request("FALL26", "2027-09-01", "2027-12-20"), "a"))
                .isInstanceOf(AdminConflictException.class).hasMessageContaining("Fall26 đã tồn tại");
        var view = service.update("Fall26", new SemesterRequest("Fall26", "Fall 2026", LocalDate.parse("2026-09-01"),
                LocalDate.parse("2026-12-20")), "admin-1");
        assertThat(view.code()).isEqualTo("Fall26");
        assertThat(view.startDate()).isEqualTo(LocalDate.parse("2026-09-01"));
    }

    @Test
    void statusFollowsTheSchoolDate() {
        assertThat(service.status(term("A", "2026-12-22", "2027-03-01"))).isEqualTo(Status.UPCOMING);
        assertThat(service.status(term("B", "2026-09-01", "2026-12-21"))).isEqualTo(Status.ONGOING);
        assertThat(service.status(term("C", "2026-09-01", "2026-12-20"))).isEqualTo(Status.ENDED);
        Semester noDates = term("D", "2026-09-01", "2026-12-20");
        noDates.setEndedAt(null);
        assertThat(service.status(noDates)).isEqualTo(Status.NO_DATES);
    }

    @Test
    void aTermWithClassesCannotBeDeleted() {
        when(mongo.count(any(Query.class), eq("class_sections"))).thenReturn(3L);
        assertThatThrownBy(() -> service.delete("SU26"))
                .isInstanceOf(AdminConflictException.class).hasMessageContaining("đang có 3 lớp");
        verify(repository, never()).delete(any());

        when(mongo.count(any(Query.class), eq("class_sections"))).thenReturn(0L);
        service.delete("SU26");
        verify(repository).delete(stored.get(0));
    }

    @Test
    void assigningAMissingClassChangesNothing() {
        when(mongo.exists(any(Query.class), eq(ClassSection.class))).thenReturn(false);
        assertThatThrownBy(() -> service.assign("SU26",
                new ClassAssignment(List.of(new ClassRef("PRO192", "SE9999")), List.of())))
                .isInstanceOf(NoSuchElementException.class).hasMessageContaining("PRO192/SE9999");
        verify(mongo, never()).updateFirst(any(Query.class), any(Update.class), eq(ClassSection.class));
        assertThatThrownBy(() -> service.assign("SU26", new ClassAssignment(List.of(), List.of())))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void assignsAndRemovesClasses() {
        when(mongo.exists(any(Query.class), eq(ClassSection.class))).thenReturn(true);
        when(mongo.find(any(Query.class), eq(ClassSection.class))).thenReturn(List.of(
                ClassSection.builder().courseId("PRO192").classId("SE1832").semesterId("SU26").build()));
        var classes = service.assign("SU26", new ClassAssignment(
                List.of(new ClassRef("PRO192", "SE1832")), List.of(new ClassRef("PRO192", "SE1833"))));
        assertThat(classes).hasSize(1);
        verify(mongo, org.mockito.Mockito.times(2))
                .updateFirst(any(Query.class), any(Update.class), eq(ClassSection.class));
    }
}
