package com.ragapi.service.staff;

import com.ragapi.controller.StaffProfileController;
import com.ragapi.dto.UpdateStaffProfileRequest;
import com.ragapi.entity.StaffProfile;
import com.ragapi.entity.User;
import com.ragapi.repository.StaffProfileRepository;
import com.ragapi.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StaffProfileServiceTest {

    private StaffProfileRepository profileRepository;
    private UserRepository userRepository;
    private StaffProfileService service;

    @BeforeEach
    void setUp() {
        profileRepository = mock(StaffProfileRepository.class);
        userRepository = mock(UserRepository.class);
        service = new StaffProfileService(profileRepository, userRepository);
        for (User user : List.of(user("t1", "TEACHER", "GV000001"), user("s1", "SENIOR_MENTOR", "SR000001"),
                user("st1", "STUDENT", "SE000001"))) {
            when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
        }
        when(profileRepository.save(any(StaffProfile.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private static User user(String id, String role, String code) {
        return User.builder().id(id).role(role).studentCode(code).build();
    }

    private static Authentication login(String id, String role) {
        return new UsernamePasswordAuthenticationToken(id, "", List.of(new SimpleGrantedAuthority("ROLE_" + role)));
    }

    @Test
    void ownerUpdatesOwnFieldsAndBlankClearsThem() {
        when(profileRepository.findById("t1"))
                .thenReturn(Optional.of(StaffProfile.builder().id("t1").officeRoom("A1").campus("HCM").build()));
        UpdateStaffProfileRequest request = new UpdateStaffProfileRequest();
        request.setExperienceYears("12");
        request.setSpecialization("  Java  ");
        request.setOfficeRoom("");
        request.setGraduationYear("2005");
        request.setTrainingInstitution("AIT");
        request.setResearchInterests("Data Science");
        request.setTeachingSubjects("OOP");

        Map<String, Object> response = service.updateProfile("t1", request, false);

        assertEquals("GV000001", response.get("staffCode"));
        assertEquals(12, response.get("experienceYears"));
        assertEquals("Java", response.get("specialization"));
        assertNull(response.get("officeRoom"));
        assertEquals(2005, response.get("graduationYear"));
        assertEquals("AIT", response.get("trainingInstitution"));
        assertEquals("Data Science", response.get("researchInterests"));
        assertEquals("OOP", response.get("teachingSubjects"));
        assertEquals("HCM", response.get("campus"));

        UpdateStaffProfileRequest clear = new UpdateStaffProfileRequest();
        clear.setExperienceYears("");
        when(profileRepository.findById("t1"))
                .thenReturn(Optional.of(StaffProfile.builder().id("t1").experienceYears(3).build()));
        assertNull(service.updateProfile("t1", clear, false).get("experienceYears"));
    }

    @Test
    void onlyAdminUpdatesWorkFields() {
        Map<String, Consumer<UpdateStaffProfileRequest>> changes = Map.of(
                "campus", request -> request.setCampus("HCM"),
                "department", request -> request.setDepartment("SE"),
                "jobTitle", request -> request.setJobTitle("Lead"),
                "position", request -> request.setPosition("Head"),
                "contractType", request -> request.setContractType("Full"),
                "joinDate", request -> request.setJoinDate("2020-01-01"),
                "employmentStatus", request -> request.setEmploymentStatus("Active"),
                "degree", request -> request.setDegree("PhD"));
        assertEquals(changes.size(), StaffProfileService.ADMIN_FIELDS.size());

        changes.forEach((field, change) -> {
            UpdateStaffProfileRequest request = new UpdateStaffProfileRequest();
            change.accept(request);
            assertThrows(AccessDeniedException.class, () -> service.updateProfile("s1", request, false), field);
        });
        verify(profileRepository, never()).save(any());

        UpdateStaffProfileRequest request = new UpdateStaffProfileRequest();
        request.setDegree("PhD");
        assertEquals("PhD", service.updateProfile("s1", request, true).get("degree"));
    }

    @Test
    void rejectsInvalidValues() {
        List<Consumer<UpdateStaffProfileRequest>> bad = List.of(
                request -> request.setDateOfBirth("2999-01-01"),
                request -> request.setSecondaryEmail("abc"),
                request -> request.setExperienceYears("-1"),
                request -> request.setExperienceYears("61"),
                request -> request.setExperienceYears("2.5"),
                request -> request.setGraduationYear("1949"),
                request -> request.setGraduationYear("2999"),
                request -> request.setGraduationYear("05"),
                request -> request.setJoinDate("01/01/2020"));
        for (Consumer<UpdateStaffProfileRequest> change : bad) {
            UpdateStaffProfileRequest request = new UpdateStaffProfileRequest();
            change.accept(request);
            assertThrows(IllegalArgumentException.class, () -> service.updateProfile("t1", request, true));
        }
        verify(profileRepository, never()).save(any());
    }

    @Test
    void listMarksStoredProfilesAndSkipsDeletedAccounts() {
        User deleted = user("t2", "TEACHER", "GV000002");
        deleted.setDeletedAt(LocalDateTime.now());
        when(userRepository.findByRoleIn(anyCollection())).thenReturn(
                List.of(user("s1", "SENIOR_MENTOR", "SR000001"), user("t1", "TEACHER", "GV000001"), deleted));
        when(profileRepository.findAll())
                .thenReturn(List.of(StaffProfile.builder().id("t1").department("SE").build()));

        List<StaffProfileService.StaffProfileRow> rows = service.list();

        assertEquals(List.of("t1", "s1"), rows.stream().map(StaffProfileService.StaffProfileRow::userId).toList());
        assertEquals("SE", rows.get(0).department());
        assertFalse(rows.get(1).hasProfile());
    }

    @Test
    void controllerChecksOwnerAndMapsErrors() {
        StaffProfileController controller = new StaffProfileController(service, null);

        assertEquals(200, controller.getProfile("t1", login("t1", "TEACHER")).getStatusCode().value());
        assertEquals(200, controller.getProfile("t1", login("a1", "ADMIN")).getStatusCode().value());
        assertEquals(403, controller.getProfile("t1", login("s1", "SENIOR_MENTOR")).getStatusCode().value());
        assertEquals(403, controller.getProfile("t1", null).getStatusCode().value());
        assertEquals(403, controller.workSummary("t1", login("s1", "SENIOR_MENTOR")).getStatusCode().value());
        assertEquals(400, controller.getProfile("st1", login("st1", "STUDENT")).getStatusCode().value());
        assertEquals(404, controller.getProfile("nobody", login("a1", "ADMIN")).getStatusCode().value());
    }

    @Test
    void deleteRemovesOnlyAStoredProfile() {
        assertThrows(NoSuchElementException.class, () -> service.delete("t1", "a1"));
        when(profileRepository.existsById("t1")).thenReturn(true);

        service.delete("t1", "a1");

        verify(profileRepository).deleteById("t1");
        verify(userRepository, never()).deleteById(anyString());
    }
}
