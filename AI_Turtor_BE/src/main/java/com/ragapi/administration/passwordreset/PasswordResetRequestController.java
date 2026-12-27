package com.ragapi.administration.passwordreset;

import com.ragapi.administration.common.CurrentActor;
import com.ragapi.administration.passwordreset.PasswordResetModels.CloseRequest;
import com.ragapi.administration.passwordreset.PasswordResetModels.RequestView;
import com.ragapi.administration.passwordreset.PasswordResetModels.ResetResult;
import com.ragapi.administration.passwordreset.PasswordResetModels.SubmitRequest;
import com.ragapi.service.security.RateLimiter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * POST /api/password-reset-requests is open (the person cannot sign in); SecurityConfig limits
 * it to POST. /api/admin/** is ADMIN only.
 */
@RestController
@RequiredArgsConstructor
@Tag(name = "Password reset requests", description = "Forgot-password requests from the login page, handled by the admin")
public class PasswordResetRequestController {

    private final PasswordResetRequestService service;

    @PostMapping("/api/password-reset-requests")
    @Operation(summary = "Public: ask the admin to reset a forgotten password")
    public Map<String, Object> submit(@RequestBody SubmitRequest body, HttpServletRequest httpRequest) {
        service.submit(body, RateLimiter.clientIp(httpRequest));
        return Map.of("sent", true, "message", PasswordResetRequestService.SENT_MESSAGE);
    }

    @GetMapping("/api/admin/password-reset-requests")
    @Operation(summary = "Admin: every request, pending first")
    public Map<String, Object> list() {
        List<RequestView> requests = service.list();
        return Map.of("requests", requests);
    }

    @GetMapping("/api/admin/password-reset-requests/pending-count")
    @Operation(summary = "Admin: number of pending requests")
    public Map<String, Long> pendingCount() {
        return Map.of("pending", service.pendingCount());
    }

    @PutMapping("/api/admin/password-reset-requests/{id}/reset")
    @Operation(summary = "Admin: set a temporary password for the account and mark the request done")
    public ResetResult reset(@PathVariable String id, Authentication authentication) {
        return service.reset(id, CurrentActor.id(authentication));
    }

    @PutMapping("/api/admin/password-reset-requests/{id}/close")
    @Operation(summary = "Admin: close the request without changing any password")
    public RequestView close(@PathVariable String id, @RequestBody(required = false) CloseRequest body,
                             Authentication authentication) {
        return service.close(id, body == null ? null : body.adminNote(), CurrentActor.id(authentication));
    }
}
