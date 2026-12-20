package com.ragapi.service.student;

import com.ragapi.dto.UpdateStudentProfileRequest;
import com.ragapi.entity.CourseEnrollment;
import com.ragapi.entity.StudentProfile;
import com.ragapi.entity.User;
import com.ragapi.repository.CourseEnrollmentRepository;
import com.ragapi.repository.StudentProfileRepository;
import com.ragapi.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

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
    private CourseEnrollmentRepository enrollmentRepository;
    private StudentProfileService service;

    @BeforeEach
    void setUp() {
        profileRepository = mock(StudentProfileRepository.class);
        userRepository = mock(UserRepository.class);
        enrollmentRepository = mock(CourseEnrollmentRepository.class);
        service = new StudentProfileService(profileRepository, userRepository, enrollmentRepository);
        when(userRepository.findById("student-1")).thenReturn(Optional.of(User.builder()
                .id("student-1")
                .studentCode("SE160001")
                .email("minh@fpt.edu.vn")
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
        request.setWard("  Phường Long Khánh  ");
        request.setReligion("");

        Map<String, Object> response = service.updateProfile("student-1", request, false);

        assertEquals("2003-05-20", response.get("dateOfBirth"));
        assertEquals("Phường Long Khánh", response.get("ward"));
        assertNull(response.get("religion"));
    }

    @Test
    void studentCannotUpdateSchoolManagedFields() {
        Map<String, Consumer<UpdateStudentProfileRequest>> changes = Map.of(
                "major", request -> request.setMajor("Software Engineering"),
                "currentTerm", request -> request.setCurrentTerm("7"),
                "campus", request -> request.setCampus("HCM"),
                "homePhone", request -> request.setHomePhone("02838221234"),
                "secondaryEmail", request -> request.setSecondaryEmail("a@example.com"));

        changes.forEach((field, change) -> {
            UpdateStudentProfileRequest request = new UpdateStudentProfileRequest();
            change.accept(request);
            assertThrows(AccessDeniedException.class, () -> service.updateProfile("student-1", request, false), field);
        });
        verify(profileRepository, never()).save(any());
    }

    @Test
    void adminUpdatesAcademicFieldsAndCampus() {
        when(profileRepository.findById("student-1")).thenReturn(Optional.empty());
        UpdateStudentProfileRequest request = new UpdateStudentProfileRequest();
        request.setMajor("Công nghệ Thông tin");
        request.setCohort("16");
        request.setCampus("HCM");

        Map<String, Object> response = service.updateProfile("student-1", request, true);

        assertEquals("Công nghệ Thông tin", response.get("major"));
        assertEquals("16", response.get("cohort"));
        assertEquals("HCM", response.get("campus"));
    }

    @Test
    void rejectsInvalidDateAndEmail() {
        UpdateStudentProfileRequest badDate = new UpdateStudentProfileRequest();
        badDate.setDateOfBirth("20/05/2003");
        UpdateStudentProfileRequest badEmail = new UpdateStudentProfileRequest();
        badEmail.setSecondaryEmail("not-an-email");
        when(profileRepository.findById("student-1")).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class, () -> service.updateProfile("student-1", badDate, false));
        assertThrows(IllegalArgumentException.class, () -> service.updateProfile("student-1", badEmail, true));
    }

    @Test
    void rejectsNonStudentAccounts() {
        when(userRepository.findById("teacher-1")).thenReturn(Optional.of(User.builder()
                .id("teacher-1")
                .role("TEACHER")
                .build()));

        assertThrows(IllegalArgumentException.class, () -> service.getProfile("teacher-1"));
    }

    @Test
    void checksPhoneAndStoresItWithoutSeparators() {
        when(profileRepository.findById("student-1")).thenReturn(Optional.empty());
        for (String phone : new String[]{"abc", "12345", "090123456x"}) {
            UpdateStudentProfileRequest bad = new UpdateStudentProfileRequest();
            bad.setHomePhone(phone);
            assertThrows(IllegalArgumentException.class, () -> service.updateProfile("student-1", bad, true));
        }
        verify(profileRepository, never()).save(any(StudentProfile.class));

        UpdateStudentProfileRequest good = new UpdateStudentProfileRequest();
        good.setHomePhone("+84 28 3822 1234");
        Map<String, Object> saved = service.updateProfile("student-1", good, true);

        assertEquals("+842838221234", saved.get("homePhone"));
    }

    private static UpdateStudentProfileRequest identity(String code, String email) {
        UpdateStudentProfileRequest request = new UpdateStudentProfileRequest();
        request.setStudentCode(code);
        request.setEmail(email);
        return request;
    }

    @Test
    void adminChangesStudentCodeAndEmailOnTheAccountAndTheEnrollments() {
        when(profileRepository.findById("student-1")).thenReturn(Optional.empty());
        when(userRepository.findByStudentCode("SE160099")).thenReturn(Optional.empty());
        when(userRepository.findByEmailIgnoreCase("minh.nv@fpt.edu.vn")).thenReturn(Optional.empty());
        CourseEnrollment enrollment = CourseEnrollment.builder().studentId("student-1").studentEmail("minh@fpt.edu.vn").build();
        when(enrollmentRepository.findByStudentId("student-1")).thenReturn(List.of(enrollment));

        Map<String, Object> saved = service.updateProfile("student-1", identity(" se160099 ", " Minh.NV@fpt.edu.vn "), true);

        assertEquals("SE160099", saved.get("studentCode"));
        assertEquals("minh.nv@fpt.edu.vn", saved.get("email"));
        verify(userRepository).save(any(User.class));
        assertEquals("minh.nv@fpt.edu.vn", enrollment.getStudentEmail());
        verify(enrollmentRepository).saveAll(List.of(enrollment));
    }

    @Test
    void unchangedIdentityDoesNotTouchTheAccount() {
        when(profileRepository.findById("student-1")).thenReturn(Optional.empty());

        service.updateProfile("student-1", identity("SE160001", "MINH@fpt.edu.vn"), true);

        verify(userRepository, never()).save(any(User.class));
        verify(enrollmentRepository, never()).saveAll(any());
    }

    @Test
    void refusesBadOrTakenStudentCodeAndEmailWithoutSavingAnything() {
        when(profileRepository.findById("student-1")).thenReturn(Optional.empty());
        User other = User.builder().id("student-2").build();
        when(userRepository.findByStudentCode("SE160002")).thenReturn(Optional.of(other));
        when(userRepository.findByEmailIgnoreCase("lan@fpt.edu.vn")).thenReturn(Optional.of(other));

        for (UpdateStudentProfileRequest bad : List.of(
                identity("160001", null), identity("SE16001", null), identity("", null), identity("SE160002", null),
                identity(null, "not-an-email"), identity(null, " "), identity(null, "Lan@fpt.edu.vn"))) {
            assertThrows(IllegalArgumentException.class, () -> service.updateProfile("student-1", bad, true));
        }
        verify(userRepository, never()).save(any(User.class));
        verify(profileRepository, never()).save(any(StudentProfile.class));
    }

    @Test
    void studentCannotChangeStudentCodeOrEmail() {
        assertThrows(AccessDeniedException.class,
                () -> service.updateProfile("student-1", identity("SE160099", null), false));
        assertThrows(AccessDeniedException.class,
                () -> service.updateProfile("student-1", identity(null, "x@fpt.edu.vn"), false));
        verify(userRepository, never()).save(any(User.class));
    }
}
