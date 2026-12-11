package com.ragapi.service.student;

import com.ragapi.dto.UpdateStudentProfileRequest;
import com.ragapi.entity.StudentProfile;
import com.ragapi.entity.User;
import com.ragapi.repository.StudentProfileRepository;
import com.ragapi.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StudentProfileServiceTest {

    private StudentProfileRepository profileRepository;
    private UserRepository userRepository;
    private StudentProfileService service;

    @BeforeEach
    void setUp() {
        profileRepository = mock(StudentProfileRepository.class);
        userRepository = mock(UserRepository.class);
        service = new StudentProfileService(profileRepository, userRepository);
        when(userRepository.findById("student-1")).thenReturn(Optional.of(User.builder()
                .id("student-1")
                .studentCode("SE160001")
                .role("STUDENT")
                .build()));
        when(profileRepository.save(any(StudentProfile.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void returnsEmptyFieldsWhenNoProfileStored() {
        when(profileRepository.findById("student-1")).thenReturn(Optional.empty());

        Map<String, Object> response = service.getProfile("student-1");

        assertEquals("SE160001", response.get("studentCode"));
        assertNull(response.get("dateOfBirth"));
        assertNull(response.get("major"));
    }

    @Test
    void studentUpdatesPersonalFieldsAndBlankClearsValue() {
        when(profileRepository.findById("student-1")).thenReturn(Optional.of(StudentProfile.builder()
                .id("student-1")
                .religion("Không")
                .build()));
        UpdateStudentProfileRequest request = new UpdateStudentProfileRequest();
        request.setDateOfBirth("2003-05-20");
        request.setParentName("  Nguyen Van A  ");
        request.setReligion("");
        request.setParentShareConsent(true);

        Map<String, Object> response = service.updateProfile("student-1", request, false);

        assertEquals("2003-05-20", response.get("dateOfBirth"));
        assertEquals("Nguyen Van A", response.get("parentName"));
        assertNull(response.get("religion"));
        assertEquals(true, response.get("parentShareConsent"));
    }

    @Test
    void studentCannotUpdateAcademicFields() {
        UpdateStudentProfileRequest request = new UpdateStudentProfileRequest();
        request.setMajor("Software Engineering");

        assertThrows(AccessDeniedException.class, () -> service.updateProfile("student-1", request, false));
        verify(profileRepository, never()).save(any());
    }

    @Test
    void adminUpdatesAcademicFields() {
        when(profileRepository.findById("student-1")).thenReturn(Optional.empty());
        UpdateStudentProfileRequest request = new UpdateStudentProfileRequest();
        request.setMajor("Công nghệ Thông tin");
        request.setCohort("16");

        Map<String, Object> response = service.updateProfile("student-1", request, true);

        assertEquals("Công nghệ Thông tin", response.get("major"));
        assertEquals("16", response.get("cohort"));
    }

    @Test
    void rejectsInvalidDateAndEmail() {
        UpdateStudentProfileRequest badDate = new UpdateStudentProfileRequest();
        badDate.setDateOfBirth("20/05/2003");
        UpdateStudentProfileRequest badEmail = new UpdateStudentProfileRequest();
        badEmail.setParentEmail("not-an-email");
        when(profileRepository.findById("student-1")).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class, () -> service.updateProfile("student-1", badDate, false));
        assertThrows(IllegalArgumentException.class, () -> service.updateProfile("student-1", badEmail, false));
    }

    @Test
    void rejectsNonStudentAccounts() {
        when(userRepository.findById("teacher-1")).thenReturn(Optional.of(User.builder()
                .id("teacher-1")
                .role("TEACHER")
                .build()));

        assertThrows(IllegalArgumentException.class, () -> service.getProfile("teacher-1"));
    }
}
