package com.ragapi.administration;

import com.ragapi.administration.common.PeopleDirectory;
import com.ragapi.administration.common.TooManyRequestsException;
import com.ragapi.administration.passwordreset.PasswordResetModels.Status;
import com.ragapi.administration.passwordreset.PasswordResetModels.SubmitRequest;
import com.ragapi.administration.passwordreset.PasswordResetRequest;
import com.ragapi.administration.passwordreset.PasswordResetRequestRepository;
import com.ragapi.administration.passwordreset.PasswordResetRequestService;
import com.ragapi.entity.User;
import com.ragapi.repository.UserRepository;
import com.ragapi.service.security.RateLimiter;
import com.ragapi.service.student.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PasswordResetRequestServiceTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final LocalDateTime NOW = LocalDateTime.parse("2026-12-22T10:00:00");

    private final PasswordResetRequestRepository repository = mock(PasswordResetRequestRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final UserService userService = mock(UserService.class);
    private final RateLimiter rateLimiter = new RateLimiter();
    private final PeopleDirectory people = mock(PeopleDirectory.class);
    private final Clock clock = Clock.fixed(NOW.atZone(ZONE).toInstant(), ZONE);
    private final PasswordResetRequestService service =
            new PasswordResetRequestService(repository, users, userService, rateLimiter, people, clock);

    private final User student = User.builder().id("u-1").email("an@fpt.edu.vn").studentCode("SE123456")
            .fullName("Nguyễn Văn An").role("STUDENT").isActive(true).build();

    @BeforeEach
    void defaults() {
        when(users.findByEmailIgnoreCase(anyString())).thenReturn(Optional.empty());
        when(users.findByStudentCode(anyString())).thenReturn(Optional.empty());
        when(repository.findFirstByUserIdAndStatus(anyString(), anyString())).thenReturn(Optional.empty());
        when(repository.findFirstByUserIdIsNullAndAccountAndStatus(anyString(), anyString())).thenReturn(Optional.empty());
        when(people.names(any())).thenReturn(Map.of("admin-1", "Quản trị viên"));
    }

    private PasswordResetRequest saved() {
        ArgumentCaptor<PasswordResetRequest> captor = ArgumentCaptor.forClass(PasswordResetRequest.class);
        verify(repository).save(captor.capture());
        return captor.getValue();
    }

    @Test
    void aStudentCodeIsMatchedToItsAccount() {
        when(users.findByStudentCode("SE123456")).thenReturn(Optional.of(student));

        service.submit(new SubmitRequest(" se123456 ", "0912 345 678", "Quên mật khẩu"), "1.1.1.1");

        PasswordResetRequest request = saved();
        assertThat(request.getAccount()).isEqualTo("SE123456");
        assertThat(request.getUserId()).isEqualTo("u-1");
        assertThat(request.getStatus()).isEqualTo("PENDING");
        assertThat(request.getContact()).isEqualTo("0912 345 678");
        assertThat(request.getSendCount()).isEqualTo(1);
        assertThat(request.getCreatedAt()).isEqualTo(NOW);
    }

    @Test
    void anUnknownAccountIsStillSavedSoTheAnswerGivesNothingAway() {
        service.submit(new SubmitRequest("Nobody@Example.com", "nobody@example.com", null), "1.1.1.1");

        PasswordResetRequest request = saved();
        assertThat(request.getUserId()).isNull();
        assertThat(request.getAccount()).isEqualTo("nobody@example.com");
    }

    @Test
    void aDeletedAccountCountsAsNotFound() {
        when(users.findByEmailIgnoreCase("an@fpt.edu.vn")).thenReturn(Optional.of(
                User.builder().id("u-1").deletedAt(NOW.minusDays(1)).build()));

        service.submit(new SubmitRequest("an@fpt.edu.vn", "an@gmail.com", null), "1.1.1.1");

        assertThat(saved().getUserId()).isNull();
    }

    @Test
    void sendingAgainUpdatesThePendingRequest() {
        when(users.findByEmailIgnoreCase("an@fpt.edu.vn")).thenReturn(Optional.of(student));
        PasswordResetRequest pending = PasswordResetRequest.builder().id("r-1").userId("u-1").account("an@fpt.edu.vn")
                .status("PENDING").contact("old@gmail.com").sendCount(1).createdAt(NOW.minusHours(3)).build();
        when(repository.findFirstByUserIdAndStatus("u-1", "PENDING")).thenReturn(Optional.of(pending));

        service.submit(new SubmitRequest("an@fpt.edu.vn", "new@gmail.com", "Gọi giúp em"), "1.1.1.1");

        PasswordResetRequest request = saved();
        assertThat(request.getId()).isEqualTo("r-1");
        assertThat(request.getContact()).isEqualTo("new@gmail.com");
        assertThat(request.getSendCount()).isEqualTo(2);
        assertThat(request.getCreatedAt()).isEqualTo(NOW.minusHours(3));
        assertThat(request.getLastSentAt()).isEqualTo(NOW);
    }

    @Test
    void theContactMustBeAnEmailOrAPhoneNumber() {
        assertThatThrownBy(() -> service.submit(new SubmitRequest("SE123456", "zalo của em", null), "1.1.1.1"))
                .hasMessageContaining("email hoặc số điện thoại");
        assertThatThrownBy(() -> service.submit(new SubmitRequest(" ", "a@b.vn", null), "1.1.1.1"))
                .hasMessageContaining("Email hoặc MSSV");
        verify(repository, never()).save(any());
    }

    @Test
    void oneAccountCanAskOnlyAFewTimesAnHour() {
        for (int i = 0; i < 3; i++) {
            service.submit(new SubmitRequest("SE999999", "a@b.vn", null), "10.0.0." + i);
        }
        assertThatThrownBy(() -> service.submit(new SubmitRequest("se999999", "a@b.vn", null), "10.0.0.9"))
                .isInstanceOf(TooManyRequestsException.class)
                .hasMessageContaining("thử lại sau");
    }

    @Test
    void oneAddressCanSendOnlyAFewRequestsAnHour() {
        for (int i = 0; i < 5; i++) {
            service.submit(new SubmitRequest("SE00000" + i, "a@b.vn", null), "2.2.2.2");
        }
        assertThatThrownBy(() -> service.submit(new SubmitRequest("SE000009", "a@b.vn", null), "2.2.2.2"))
                .isInstanceOf(TooManyRequestsException.class);
    }

    @Test
    void resetSetsATemporaryPasswordAndMarksTheRequestDone() {
        when(repository.findById("r-1")).thenReturn(Optional.of(PasswordResetRequest.builder().id("r-1")
                .userId("u-1").account("SE123456").contact("an@fpt.edu.vn").status("PENDING").build()));
        when(userService.resetPasswordByAdmin("u-1")).thenReturn("Abc234xyzQ");
        when(users.findById("u-1")).thenReturn(Optional.of(student));

        var result = service.reset("r-1", "admin-1");

        assertThat(result.temporaryPassword()).isEqualTo("Abc234xyzQ");
        assertThat(result.request().status()).isEqualTo(Status.DONE);
        assertThat(result.request().handledByName()).isEqualTo("Quản trị viên");
        assertThat(result.request().contactIsAccountEmail()).isTrue();
        PasswordResetRequest request = saved();
        assertThat(request.getHandledAt()).isEqualTo(NOW);
        assertThat(request.getHandledBy()).isEqualTo("admin-1");
    }

    @Test
    void resetIsRefusedWithoutAnAccountForTheOwnAccountAndWhenAlreadyHandled() {
        when(repository.findById("no-account")).thenReturn(Optional.of(PasswordResetRequest.builder()
                .id("no-account").status("PENDING").build()));
        when(repository.findById("mine")).thenReturn(Optional.of(PasswordResetRequest.builder()
                .id("mine").userId("admin-1").status("PENDING").build()));
        when(repository.findById("done")).thenReturn(Optional.of(PasswordResetRequest.builder()
                .id("done").userId("u-1").status("DONE").build()));

        assertThatThrownBy(() -> service.reset("no-account", "admin-1")).hasMessageContaining("không khớp tài khoản");
        assertThatThrownBy(() -> service.reset("mine", "admin-1")).hasMessageContaining("chính bạn");
        assertThatThrownBy(() -> service.reset("done", "admin-1")).hasMessageContaining("đã được xử lý");
        verify(userService, never()).resetPasswordByAdmin(anyString());
    }

    @Test
    void closeKeepsThePasswordAndStoresTheReason() {
        when(repository.findById("r-1")).thenReturn(Optional.of(PasswordResetRequest.builder().id("r-1")
                .userId("u-1").status("PENDING").build()));
        when(users.findById("u-1")).thenReturn(Optional.of(student));

        var view = service.close("r-1", " Không phải chủ tài khoản ", "admin-1");

        assertThat(view.status()).isEqualTo(Status.CLOSED);
        assertThat(view.adminNote()).isEqualTo("Không phải chủ tài khoản");
        verify(userService, never()).resetPasswordByAdmin(anyString());
    }

    @Test
    void theListShowsPendingFirstAndWarnsWhenTheContactIsNotTheAccountEmail() {
        when(repository.findAll()).thenReturn(List.of(
                PasswordResetRequest.builder().id("done").status("DONE").userId("u-1").createdAt(NOW.minusDays(2))
                        .handledAt(NOW.minusDays(1)).handledBy("admin-1").build(),
                PasswordResetRequest.builder().id("new").status("PENDING").userId("u-1").contact("other@gmail.com")
                        .createdAt(NOW.minusHours(1)).build(),
                PasswordResetRequest.builder().id("old").status("PENDING").account("x@y.vn")
                        .createdAt(NOW.minusHours(5)).build()));
        when(users.findAllById(any())).thenReturn(List.of(student));

        var list = service.list();

        assertThat(list).extracting(v -> v.id()).containsExactly("old", "new", "done");
        assertThat(list.get(0).user()).isNull();
        assertThat(list.get(1).user().studentCode()).isEqualTo("SE123456");
        assertThat(list.get(1).contactIsAccountEmail()).isFalse();
        assertThat(list.get(2).handledByName()).isEqualTo("Quản trị viên");
    }

    @Test
    void fixedClockIsUsed() {
        assertThat(Instant.now(clock)).isEqualTo(NOW.atZone(ZONE).toInstant());
    }
}
