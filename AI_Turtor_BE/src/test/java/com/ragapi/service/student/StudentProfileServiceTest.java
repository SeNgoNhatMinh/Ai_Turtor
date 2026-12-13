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
                "parentName", request -> request.setParentName("Nguyen Van A"),
                "passportNumber", request -> request.setPassportNumber("B1234567"),
                "secondaryEmail", request -> request.setSecondaryEmail("a@example.com"),
                "parentShareConsent", request -> request.setParentShareConsent(true));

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
        badEmail.setParentEmail("not-an-email");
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
    void checksPhoneAndIdNumberAndStoresThemWithoutSeparators() {
        when(profileRepository.findById("student-1")).thenReturn(Optional.empty());
        for (String phone : new String[]{"abc", "12345", "090123456x"}) {
            UpdateStudentProfileRequest bad = new UpdateStudentProfileRequest();
            bad.setParentPhone(phone);
            assertThrows(IllegalArgumentException.class, () -> service.updateProfile("student-1", bad, true));
        }
        for (String id : new String[]{"abcdefghi", "1234567890", "01234567890123"}) {
            UpdateStudentProfileRequest bad = new UpdateStudentProfileRequest();
            bad.setIdNumber(id);
            assertThrows(IllegalArgumentException.class, () -> service.updateProfile("student-1", bad, false));
        }
        verify(profileRepository, never()).save(any(StudentProfile.class));

        UpdateStudentProfileRequest good = new UpdateStudentProfileRequest();
        good.setParentPhone("0901 234.567");
        good.setHomePhone("+84 28 3822 1234");
        good.setIdNumber("012 345 678 901");
        Map<String, Object> saved = service.updateProfile("student-1", good, true);

        assertEquals("0901234567", saved.get("parentPhone"));
        assertEquals("+842838221234", saved.get("homePhone"));
        assertEquals("012345678901", saved.get("idNumber"));
    }

    @Test
    void insuranceEndDateCannotBeBeforeTheStoredStartDate() {
        when(profileRepository.findById("student-1")).thenReturn(Optional.of(StudentProfile.builder()
                .id("student-1")
                .healthInsuranceFrom("2026-01-01")
                .build()));
        UpdateStudentProfileRequest request = new UpdateStudentProfileRequest();
        request.setHealthInsuranceTo("2025-12-31");
        assertThrows(IllegalArgumentException.class, () -> service.updateProfile("student-1", request, false));

        request.setHealthInsuranceTo("2026-12-31");
        assertEquals("2026-12-31", service.updateProfile("student-1", request, false).get("healthInsuranceTo"));
    }

    @Test
    void idIssuedDateCannotBeInTheFuture() {
        when(profileRepository.findById("student-1")).thenReturn(Optional.empty());
        UpdateStudentProfileRequest request = new UpdateStudentProfileRequest();
        request.setIdIssuedDate(java.time.LocalDate.now().plusDays(1).toString());
        assertThrows(IllegalArgumentException.class, () -> service.updateProfile("student-1", request, false));
    }
}
