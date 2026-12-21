package com.ragapi.administration.announcement;

import com.ragapi.administration.announcement.AnnouncementModels.AnnouncementRequest;
import com.ragapi.administration.announcement.AnnouncementModels.AnnouncementView;
import com.ragapi.administration.announcement.AnnouncementModels.ShownAnnouncement;
import com.ragapi.administration.common.CurrentActor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** /api/admin/** is ADMIN only (SecurityConfig); /api/announcements/me needs any signed-in user. */
@RestController
@RequiredArgsConstructor
@Tag(name = "Announcements", description = "Notices from the admin to all users, a role, a course or a class")
public class AnnouncementController {

    private final AnnouncementService service;

    @GetMapping("/api/admin/announcements")
    @Operation(summary = "Admin: every announcement with its status and number of recipients")
    public Map<String, List<AnnouncementView>> list() {
        return Map.of("announcements", service.list());
    }

    @PostMapping("/api/admin/announcements")
    @Operation(summary = "Admin: create an announcement")
    public AnnouncementView create(@RequestBody AnnouncementRequest request, Authentication authentication) {
        return service.create(request, CurrentActor.id(authentication));
    }

    @PutMapping("/api/admin/announcements/{id}")
    @Operation(summary = "Admin: edit an announcement")
    public AnnouncementView update(@PathVariable String id, @RequestBody AnnouncementRequest request,
                                   Authentication authentication) {
        return service.update(id, request, CurrentActor.id(authentication));
    }

    @DeleteMapping("/api/admin/announcements/{id}")
    @Operation(summary = "Admin: delete an announcement")
    public Map<String, Object> delete(@PathVariable String id) {
        service.delete(id);
        return Map.of("id", id, "deleted", true);
    }

    @GetMapping("/api/announcements/me")
    @Operation(summary = "Announcements shown now to the signed-in user")
    public Map<String, List<ShownAnnouncement>> mine(Authentication authentication) {
        List<String> roles = authentication == null ? List.of() : authentication.getAuthorities().stream()
                .map(a -> a.getAuthority().replaceFirst("^ROLE_", ""))
                .toList();
        return Map.of("announcements", service.forUser(CurrentActor.id(authentication), roles));
    }
}
