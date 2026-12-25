package com.ragapi.service.auth;

import com.ragapi.administration.accounts.EnrollmentAccountLinker;
import com.ragapi.dto.UserLoginResponse;
import com.ragapi.entity.User;
import com.ragapi.repository.UserRepository;
import com.ragapi.repository.MentorRepository;
import com.ragapi.util.StudentCodeAllocator;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Locale;
import java.util.UUID;

@Service
public class GoogleLoginService {
    private final GoogleTokenVerifier tokenVerifier;
    private final UserRepository userRepository;
    private final MentorRepository mentorRepository;
    private final EnrollmentAccountLinker enrollmentAccountLinker;

    public GoogleLoginService(GoogleTokenVerifier tokenVerifier, UserRepository userRepository,
                              MentorRepository mentorRepository, EnrollmentAccountLinker enrollmentAccountLinker) {
        this.tokenVerifier = tokenVerifier;
        this.userRepository = userRepository;
        this.mentorRepository = mentorRepository;
        this.enrollmentAccountLinker = enrollmentAccountLinker;
    }

    public UserLoginResponse login(String credential) {
        GoogleTokenVerifier.GoogleIdentity identity = tokenVerifier.verify(credential);
        String email = identity.email().toLowerCase(Locale.ROOT);
        if (email.indexOf('@') <= 0 || email.endsWith("@")) {
            throw new IllegalArgumentException("Invalid Google email");
        }
        User user = userRepository.findByGoogleSubject(identity.subject()).orElse(null);
        boolean created = false;
        if (user == null) {
            user = userRepository.findByEmailIgnoreCase(email).orElse(null);
            if (user != null) {
                // An unlinked password account may only be claimed when Google is
                // authoritative for its email. Privileged accounts never auto-link.
                boolean gmail = email.endsWith("@gmail.com");
                boolean workspace = identity.hostedDomain() != null
                        && email.endsWith("@" + identity.hostedDomain().toLowerCase(Locale.ROOT));
                if (!"STUDENT".equalsIgnoreCase(user.getRole()) || (!gmail && !workspace)
                        || user.getGoogleSubject() != null) {
                    throw new IllegalArgumentException("This account cannot be linked automatically");
                }
                user.setGoogleSubject(identity.subject());
            } else {
                if (mentorRepository.findByEmailIgnoreCase(email).isPresent()) {
                    throw new IllegalArgumentException("This account cannot be linked automatically");
                }
                LocalDateTime now = LocalDateTime.now();
                user = User.builder()
                        .id(UUID.randomUUID().toString())
                        .email(email)
                        .googleSubject(identity.subject())
                        .fullName(identity.name() == null || identity.name().isBlank()
                                ? email.substring(0, email.indexOf('@')) : identity.name().trim())
                        .role("STUDENT")
                        .isActive(true)
                        .isEmailVerified(true)
                        .emailVerifiedAt(now)
                        .studentCode(StudentCodeAllocator.allocateForRole("STUDENT", userRepository::existsByStudentCode))
                        .createdAt(now)
                        .build();
                created = true;
            }
        }
        if (!Boolean.TRUE.equals(user.getIsActive()) || !"STUDENT".equalsIgnoreCase(user.getRole())) {
            throw new IllegalArgumentException("Google sign-in is unavailable for this account");
        }
        user.setLastLoginAt(LocalDateTime.now());
        user.setUpdatedAt(LocalDateTime.now());
        user = userRepository.save(user);
        if (created) {
            // A class enrollment made earlier with this email gets the new account id.
            enrollmentAccountLinker.linkNewAccounts(java.util.List.of(user));
        }
        return UserLoginResponse.builder()
                .userId(user.getId()).email(user.getEmail()).fullName(user.getFullName())
                .avatarUrl(user.getAvatarUrl()).role(user.getRole())
                .message("Đăng nhập bằng Google thành công")
                .build();
    }
}
