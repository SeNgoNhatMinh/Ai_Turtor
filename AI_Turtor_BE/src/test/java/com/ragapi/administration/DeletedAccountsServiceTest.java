package com.ragapi.administration;

import com.ragapi.administration.accounts.DeletedAccountsService;
import com.ragapi.administration.common.PeopleDirectory;
import com.ragapi.entity.User;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DeletedAccountsServiceTest {

    private final MongoTemplate mongo = mock(MongoTemplate.class);
    private final PeopleDirectory people = mock(PeopleDirectory.class);
    private final DeletedAccountsService service = new DeletedAccountsService(mongo, people);

    @Test
    void showsWhoDeletedTheAccountAndWhy() {
        LocalDateTime at = LocalDateTime.parse("2026-12-20T09:00:00");
        when(mongo.find(any(Query.class), eq(User.class))).thenReturn(List.of(
                User.builder().id("u-1").studentCode("SE111111").role("STUDENT").deletedAt(at).deletedBy("admin-1")
                        .deletionReason("ADMIN_ACCOUNT_DELETION").build(),
                User.builder().id("u-2").studentCode("GV222222").role("MENTOR").deletedAt(at).deletedBy("gone")
                        .deletionReason("Nghỉ việc").build()));
        when(people.names(any())).thenReturn(Map.of("admin-1", "Quản trị viên"));

        var accounts = service.list("se1", "teacher");

        assertThat(accounts.get(0).deletedByName()).isEqualTo("Quản trị viên");
        assertThat(accounts.get(0).reason()).isNull();
        assertThat(accounts.get(1).role()).isEqualTo("TEACHER");
        assertThat(accounts.get(1).reason()).isEqualTo("Nghỉ việc");
        assertThat(accounts.get(1).deletedByName()).isNull();

        ArgumentCaptor<Query> query = ArgumentCaptor.forClass(Query.class);
        verify(mongo).find(query.capture(), eq(User.class));
        String json = query.getValue().getQueryObject().toJson();
        assertThat(json).contains("deletedAt", "MENTOR", "$or");
        assertThat(query.getValue().getLimit()).isEqualTo(1000);
    }

    @Test
    void anUnknownRoleIsRefused() {
        assertThatThrownBy(() -> service.list(null, "guest")).hasMessageContaining("Vai trò");
    }
}
