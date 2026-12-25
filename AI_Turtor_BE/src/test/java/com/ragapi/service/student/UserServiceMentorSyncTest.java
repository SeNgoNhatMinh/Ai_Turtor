package com.ragapi.service.student;

import com.ragapi.dto.UpdateUserProfileRequest;
import com.ragapi.entity.Mentor;
import com.ragapi.entity.User;
import com.ragapi.repository.MentorRepository;
import com.ragapi.repository.UserRepository;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The mentor record overwrites the account at every start, so both must hold the new phone. */
class UserServiceMentorSyncTest {

    private final UserRepository users = mock(UserRepository.class);
    private final MentorRepository mentors = mock(MentorRepository.class);
    private final UserService service = new UserService(users, mentors, null, null, null, null, null);

    private void updatePhone(String role) {
        when(users.findById("u1")).thenReturn(Optional.of(
                User.builder().id("u1").email("u@x.vn").fullName("An").phone("0900000000").role(role).build()));
        when(users.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
        UpdateUserProfileRequest request = new UpdateUserProfileRequest();
        request.setPhone("0901234567");
        service.updateProfile("u1", request);
    }

    @Test
    void teacherPhoneIsSavedOnTheMentorRecordToo() {
        Mentor mentor = Mentor.builder().id("u1").mentorName("An").phone("0900000000").build();
        when(mentors.findByEmail("u@x.vn")).thenReturn(Optional.of(mentor));

        updatePhone("TEACHER");

        assertEquals("0901234567", mentor.getPhone());
        verify(mentors).save(mentor);
    }

    @Test
    void studentUpdateDoesNotTouchMentors() {
        updatePhone("STUDENT");
        verifyNoInteractions(mentors);
    }
}
