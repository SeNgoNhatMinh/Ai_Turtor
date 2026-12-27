package com.ragapi.administration.outreach;

import com.ragapi.administration.outreach.OutreachModels.MessageRequest;
import com.ragapi.administration.outreach.OutreachModels.Overview;
import com.ragapi.administration.outreach.OutreachModels.Sent;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** /api/admin/** is ADMIN only (SecurityConfig). */
@RestController
@RequestMapping("/api/admin/outreach")
@RequiredArgsConstructor
@Tag(name = "Admin outreach", description = "Message one student, remind the teacher of an unanswered question")
public class OutreachController {

    private final OutreachService service;

    @GetMapping
    @Operation(summary = "Admin: latest message per student and latest reminder per question")
    public Overview overview() {
        return service.overview();
    }

    @PostMapping("/students/{studentId}/message")
    @Operation(summary = "Admin: send a message to one student's notification bell")
    public Sent message(@PathVariable String studentId, @RequestBody MessageRequest body) {
        return service.messageStudent(studentId, body.text());
    }

    @PostMapping("/questions/{escalationId}/remind")
    @Operation(summary = "Admin: remind the teacher of a question that has no reply yet")
    public Sent remind(@PathVariable String escalationId) {
        return service.remindTeacher(escalationId);
    }
}
