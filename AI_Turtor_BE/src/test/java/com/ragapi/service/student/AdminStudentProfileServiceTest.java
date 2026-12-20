package com.ragapi.service.student;

import com.ragapi.controller.AdminStudentProfileController;
import com.ragapi.entity.StudentProfile;
import com.ragapi.entity.User;
import com.ragapi.repository.StudentProfileRepository;
import com.ragapi.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AdminStudentProfileServiceTest {

    private MongoTemplate mongoTemplate;
    private UserRepository userRepository;
    private StudentProfileRepository profileRepository;
    private AdminStudentProfileService service;

    @BeforeEach
    void setUp() {
        mongoTemplate = mock(MongoTemplate.class);
        userRepository = mock(UserRepository.class);
        profileRepository = mock(StudentProfileRepository.class);
        service = new AdminStudentProfileService(mongoTemplate, userRepository, profileRepository);
        when(userRepository.findById("student-1")).thenReturn(Optional.of(user("student-1", "STUDENT")));
        when(userRepository.findById("teacher-1")).thenReturn(Optional.of(user("teacher-1", "TEACHER")));
    }

    private static User user(String id, String role) {
        return User.builder().id(id).studentCode("SE-" + id).fullName("Name " + id).role(role).build();
    }

    @Test
    void listJoinsStudentsWithTheirProfile() {
        User locked = user("student-2", "STUDENT");
        locked.setIsActive(false);
        when(mongoTemplate.find(any(Query.class), eq(User.class)))
                .thenReturn(List.of(user("student-1", "STUDENT"), locked));
        when(mongoTemplate.find(any(Query.class), eq(StudentProfile.class)))
                .thenReturn(List.of(StudentProfile.builder().id("student-1").major("SE").cohort("16").build()));

        List<AdminStudentProfileService.StudentProfileRow> rows = service.list();

        assertEquals(2, rows.size());
        assertTrue(rows.get(0).hasProfile());
        assertEquals("SE", rows.get(0).major());
        assertEquals("16", rows.get(0).cohort());
        assertFalse(rows.get(1).hasProfile());
        assertNull(rows.get(1).major());
        assertFalse(rows.get(1).active());
    }

    @Test
    void listLeavesOutDeletedAccounts() {
        when(mongoTemplate.find(any(Query.class), eq(User.class))).thenReturn(List.of());
        when(mongoTemplate.find(any(Query.class), eq(StudentProfile.class))).thenReturn(List.of());

        service.list();

        // An account deleted by an admin keeps its row (deletedAt set); the list must ask only for live ones.
        verify(mongoTemplate).find(argThat((Query query) -> query.getQueryObject().containsKey("deletedAt")
                && query.getQueryObject().get("deletedAt") == null), eq(User.class));
    }

    @Test
    void deleteRemovesOnlyTheProfile() {
        when(profileRepository.existsById("student-1")).thenReturn(true);

        service.delete("student-1", "admin-1");

        verify(profileRepository).deleteById("student-1");
        verify(userRepository, never()).deleteById(anyString());
    }

    @Test
    void deleteRejectsMissingProfileMissingUserAndOtherRoles() {
        when(userRepository.findById("nobody")).thenReturn(Optional.empty());

        assertThrows(NoSuchElementException.class, () -> service.delete("student-1", "admin-1"));
        assertThrows(NoSuchElementException.class, () -> service.delete("nobody", "admin-1"));
        assertThrows(IllegalArgumentException.class, () -> service.delete("teacher-1", "admin-1"));
        verify(profileRepository, never()).deleteById(anyString());
    }

    @Test
    void controllerMapsErrorsToHttpStatuses() {
        AdminStudentProfileController controller = new AdminStudentProfileController(service);
        when(profileRepository.existsById("student-1")).thenReturn(true);

        assertEquals(200, controller.delete("student-1", null).getStatusCode().value());
        assertEquals(400, controller.delete("teacher-1", null).getStatusCode().value());
        assertEquals(404, controller.delete("nobody", null).getStatusCode().value());
    }
}
