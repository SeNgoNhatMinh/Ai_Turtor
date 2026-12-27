package com.ragapi.administration.passwordreset;

import com.ragapi.administration.common.PeopleDirectory;
import com.ragapi.administration.common.Text;
import com.ragapi.administration.common.TooManyRequestsException;
import com.ragapi.administration.passwordreset.PasswordResetModels.AccountSummary;
import com.ragapi.administration.passwordreset.PasswordResetModels.RequestView;
import com.ragapi.administration.passwordreset.PasswordResetModels.ResetResult;
import com.ragapi.administration.passwordreset.PasswordResetModels.Status;
import com.ragapi.administration.passwordreset.PasswordResetModels.SubmitRequest;
import com.ragapi.entity.User;
import com.ragapi.repository.UserRepository;
import com.ragapi.service.security.RateLimiter;
import com.ragapi.service.student.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class PasswordResetRequestService {

    /** Same answer whether or not the account exists, so the form cannot be used to find accounts. */
    public static final String SENT_MESSAGE =
            "Đã gửi yêu cầu. Admin sẽ kiểm tra và liên hệ với bạn qua thông tin liên lạc đã ghi.";

    static final int PER_IP_LIMIT = 5;
    static final int PER_ACCOUNT_LIMIT = 3;
    static final long WINDOW_MS = 60 * 60 * 1000L;

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final Pattern PHONE = Pattern.compile("^\\+?[0-9]{9,12}$");

    private final PasswordResetRequestRepository repository;
    private final UserRepository userRepository;
    private final UserService userService;
    private final RateLimiter rateLimiter;
    private final PeopleDirectory people;
    private final Clock clock;

    /** Saves a request from the login page. Sending again while one is pending updates that one. */
    public void submit(SubmitRequest body, String clientIp) {
        if (body == null) throw new IllegalArgumentException("Thiếu dữ liệu yêu cầu.");
        String account = normalizeAccount(Text.required(body.account(), "Email hoặc MSSV", 254));
        String contact = validContact(Text.required(body.contact(), "Thông tin liên lạc", 254));
        String note = Text.maxLength(Text.trim(body.note()), "Ghi chú", 500);

        limit("pwreset:ip:" + clientIp, PER_IP_LIMIT);
        limit("pwreset:account:" + account, PER_ACCOUNT_LIMIT);

        String userId = findAccount(account).map(User::getId).orElse(null);
        LocalDateTime now = LocalDateTime.now(clock);
        String pending = Status.PENDING.name();
        PasswordResetRequest request = (userId != null
                ? repository.findFirstByUserIdAndStatus(userId, pending)
                : repository.findFirstByUserIdIsNullAndAccountAndStatus(account, pending))
                .orElseGet(() -> PasswordResetRequest.builder()
                        .id(UUID.randomUUID().toString())
                        .account(account)
                        .userId(userId)
                        .status(pending)
                        .createdAt(now)
                        .build());
        request.setContact(contact);
        request.setNote(note);
        request.setLastSentAt(now);
        request.setSendCount(request.getSendCount() + 1);
        repository.save(request);
    }

    /** Pending first (oldest first, so nobody waits too long), then the handled ones, newest first. */
    public List<RequestView> list() {
        List<PasswordResetRequest> all = repository.findAll();
        Map<String, User> users = userRepository.findAllById(all.stream()
                        .map(PasswordResetRequest::getUserId).filter(Objects::nonNull).distinct().toList())
                .stream().collect(Collectors.toMap(User::getId, Function.identity(), (a, b) -> a));
        Map<String, String> names = people.names(all.stream().map(PasswordResetRequest::getHandledBy).toList());
        Comparator<PasswordResetRequest> order = Comparator
                .comparing((PasswordResetRequest r) -> !Status.PENDING.name().equals(r.getStatus()))
                .thenComparing(r -> Status.PENDING.name().equals(r.getStatus())
                        ? r.getCreatedAt() : null, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(r -> Optional.ofNullable(r.getHandledAt()).orElse(r.getCreatedAt()),
                        Comparator.nullsLast(Comparator.reverseOrder()));
        return all.stream().sorted(order).map(r -> view(r, users.get(r.getUserId()), names)).toList();
    }

    public long pendingCount() {
        return repository.countByStatus(Status.PENDING.name());
    }

    /** Sets a temporary password for the account of a pending request and marks it done. */
    public ResetResult reset(String id, String actorId) {
        PasswordResetRequest request = pending(id);
        if (request.getUserId() == null) {
            throw new IllegalArgumentException("Yêu cầu này không khớp tài khoản nào nên không đặt lại được.");
        }
        if (request.getUserId().equals(actorId)) {
            throw new IllegalArgumentException("Không đặt lại mật khẩu của chính bạn ở đây.");
        }
        String temporaryPassword = userService.resetPasswordByAdmin(request.getUserId());
        LocalDateTime now = LocalDateTime.now(clock);
        request.setStatus(Status.DONE.name());
        request.setHandledAt(now);
        request.setHandledBy(actorId);
        repository.save(request);
        User user = userRepository.findById(request.getUserId()).orElse(null);
        return new ResetResult(view(request, user, people.names(List.of(actorId))), temporaryPassword);
    }

    /** Closes a pending request without changing any password, e.g. when it was not sent by the account owner. */
    public RequestView close(String id, String adminNote, String actorId) {
        PasswordResetRequest request = pending(id);
        request.setStatus(Status.CLOSED.name());
        request.setAdminNote(Text.maxLength(Text.trim(adminNote), "Ghi chú", 500));
        request.setHandledAt(LocalDateTime.now(clock));
        request.setHandledBy(actorId);
        repository.save(request);
        User user = request.getUserId() == null ? null : userRepository.findById(request.getUserId()).orElse(null);
        return view(request, user, people.names(List.of(actorId)));
    }

    private PasswordResetRequest pending(String id) {
        PasswordResetRequest request = repository.findById(id == null ? "" : id)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy yêu cầu."));
        if (!Status.PENDING.name().equals(request.getStatus())) {
            throw new IllegalArgumentException("Yêu cầu này đã được xử lý.");
        }
        return request;
    }

    private void limit(String key, int max) {
        if (!rateLimiter.tryAcquire(key, max, WINDOW_MS)) {
            long seconds = rateLimiter.retryAfterSeconds(key, WINDOW_MS);
            throw new TooManyRequestsException("Bạn đã gửi nhiều yêu cầu. Vui lòng thử lại sau "
                    + Math.max(1, (seconds + 59) / 60) + " phút.", seconds);
        }
    }

    /** Emails are compared in lower case, student codes in upper case. */
    static String normalizeAccount(String value) {
        return value.contains("@") ? value.toLowerCase(Locale.ROOT) : value.toUpperCase(Locale.ROOT);
    }

    static String validContact(String value) {
        if (EMAIL.matcher(value).matches()) return value;
        String digits = value.replaceAll("[\\s.\\-()]", "");
        if (PHONE.matcher(digits).matches()) return value;
        throw new IllegalArgumentException("Thông tin liên lạc phải là email hoặc số điện thoại.");
    }

    /** The account the person means; deleted accounts are treated as not found. */
    private Optional<User> findAccount(String account) {
        Optional<User> user = account.contains("@")
                ? userRepository.findByEmailIgnoreCase(account)
                : userRepository.findByStudentCode(account);
        return user.filter(u -> u.getDeletedAt() == null);
    }

    private static RequestView view(PasswordResetRequest r, User user, Map<String, String> names) {
        AccountSummary summary = user == null ? null : new AccountSummary(user.getId(), user.getFullName(),
                user.getEmail(), user.getStudentCode(), user.getRole(),
                Boolean.FALSE.equals(user.getIsActive()), user.getDeletedAt() != null);
        boolean contactIsEmail = user != null && user.getEmail() != null && r.getContact() != null
                && user.getEmail().equalsIgnoreCase(r.getContact().strip());
        return new RequestView(r.getId(), r.getAccount(), r.getContact(), r.getNote(), status(r),
                r.getCreatedAt(), r.getLastSentAt(), r.getSendCount(), summary, contactIsEmail,
                r.getHandledAt(), r.getHandledBy(), PeopleDirectory.nameOf(names, r.getHandledBy()),
                r.getAdminNote());
    }

    private static Status status(PasswordResetRequest r) {
        return Stream.of(Status.values()).filter(s -> s.name().equals(r.getStatus())).findFirst()
                .orElse(Status.PENDING);
    }
}
