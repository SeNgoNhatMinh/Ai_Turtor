package com.ragapi.service.admin;

import com.ragapi.entity.User;
import com.ragapi.harness.entity.QuestionEscalation;
import com.ragapi.repository.MentorRepository;
import com.ragapi.harness.repository.QuestionEscalationRepository;
import com.ragapi.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminDashboardStatsTest {

    @Mock UserRepository userRepository;
    @Mock MentorRepository mentorRepository;
    @Mock QuestionEscalationRepository escalationRepository;
    @Mock UserOwnedRecordCleanup cleanup;
    @Mock MongoTemplate mongoTemplate;
    @Mock com.ragapi.repository.CourseRepository courseRepository;

    @InjectMocks AdminDashboardService service;

    @Test
    void supportRequestCountIsTheAdminListNotEveryStoredRequest() {
        User active = User.builder().id("s1").role("STUDENT").isActive(true).build();
        User locked = User.builder().id("s2").role("STUDENT").isActive(false).build();
        when(userRepository.findAll()).thenReturn(List.of(active, locked));
        when(escalationRepository.findAll()).thenReturn(List.of(
                QuestionEscalation.builder().id("e1").userId("s1").status("OFFERED").build(),
                QuestionEscalation.builder().id("e2").userId("s1").status("CANCELLED")
                        .hiddenFromAdminAt(LocalDateTime.now()).build(),
                QuestionEscalation.builder().id("e3").userId("s2").status("OFFERED").build()));
        when(mongoTemplate.count(any(Query.class), eq(User.class))).thenReturn(2L);
        when(mentorRepository.count()).thenReturn(1L);

        Map<String, Object> stats = service.getDashboardStats();

        assertThat(stats).containsEntry("escalations", 1L).containsEntry("users", 2L).containsEntry("mentors", 1L);
    }
}
