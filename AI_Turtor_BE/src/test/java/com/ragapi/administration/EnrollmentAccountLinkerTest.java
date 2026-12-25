package com.ragapi.administration;

import com.ragapi.administration.accounts.EnrollmentAccountLinker;
import com.ragapi.entity.CourseEnrollment;
import com.ragapi.entity.User;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Enrollments made with a student code or email before the account existed get the account id. */
class EnrollmentAccountLinkerTest {

    private final MongoTemplate mongo = mock(MongoTemplate.class);
    private final EnrollmentAccountLinker linker = new EnrollmentAccountLinker(mongo);

    private static User student(String id, String code, String email) {
        return User.builder().id(id).studentCode(code).email(email).role("STUDENT").build();
    }

    private static CourseEnrollment row(String id, String studentId, String classId) {
        return CourseEnrollment.builder().id(id).studentId(studentId).courseId("PRF192").classId(classId).build();
    }

    @Test
    void linksRowsKeyedByCodeOrEmailInAnyCase() {
        when(mongo.find(any(Query.class), eq(CourseEnrollment.class))).thenReturn(List.of(
                row("e1", "se172839", "SE1801"),
                row("e2", "An@FPT.edu.vn", "SE1802")));

        int linked = linker.linkNewAccounts(List.of(student("u1", "SE172839", "An@FPT.edu.vn")));

        assertThat(linked).isEqualTo(2);
        ArgumentCaptor<Query> find = ArgumentCaptor.forClass(Query.class);
        verify(mongo).find(find.capture(), eq(CourseEnrollment.class));
        @SuppressWarnings("unchecked")
        Collection<Object> keys = (Collection<Object>) ((Document) find.getValue().getQueryObject().get("studentId")).get("$in");
        assertThat(keys).contains("SE172839", "se172839", "An@FPT.edu.vn", "an@fpt.edu.vn");

        ArgumentCaptor<Update> update = ArgumentCaptor.forClass(Update.class);
        verify(mongo, times(2)).updateFirst(any(Query.class), update.capture(), eq(CourseEnrollment.class));
        Document set = (Document) update.getValue().getUpdateObject().get("$set");
        assertThat(set.get("studentId")).isEqualTo("u1");
        assertThat(set.get("studentCode")).isEqualTo("SE172839");
        assertThat(set.get("studentEmail")).isEqualTo("An@FPT.edu.vn");
    }

    @Test
    void keepsTheRowWhenTheAccountIsAlreadyInThatClass() {
        when(mongo.find(any(Query.class), eq(CourseEnrollment.class))).thenReturn(List.of(row("e1", "SE172839", "SE1801")));
        when(mongo.exists(argThat((Query q) -> "u1".equals(q.getQueryObject().get("studentId"))), eq(CourseEnrollment.class)))
                .thenReturn(true);

        assertThat(linker.linkNewAccounts(List.of(student("u1", "SE172839", null)))).isZero();
        verify(mongo, never()).updateFirst(any(Query.class), any(Update.class), eq(CourseEnrollment.class));
    }

    @Test
    void ignoresStaffDeletedAndEmptyInput() {
        User teacher = User.builder().id("t1").email("gv@fpt.edu.vn").role("TEACHER").build();
        User deleted = student("u2", "SE000001", "x@fpt.edu.vn");
        deleted.setDeletedAt(LocalDateTime.now());

        assertThat(linker.linkNewAccounts(List.of(teacher, deleted))).isZero();
        assertThat(linker.linkNewAccounts(List.of())).isZero();
        assertThat(linker.linkNewAccounts(null)).isZero();
        verify(mongo, never()).find(any(Query.class), eq(CourseEnrollment.class));
    }
}
