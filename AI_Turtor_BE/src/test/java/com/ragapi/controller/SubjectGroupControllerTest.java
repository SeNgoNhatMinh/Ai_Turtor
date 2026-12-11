package com.ragapi.controller;

import com.ragapi.dto.SubjectGroupRequest;
import com.ragapi.entity.SubjectGroup;
import com.ragapi.service.course.SubjectGroupService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;
import java.util.NoSuchElementException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SubjectGroupControllerTest {

    private SubjectGroupService service;
    private SubjectGroupController controller;

    @BeforeEach
    void setUp() {
        service = mock(SubjectGroupService.class);
        controller = new SubjectGroupController(service);
    }

    @Test
    void createReturns201AndPassesTheCallerAsActor() {
        SubjectGroupRequest request = SubjectGroupRequest.builder().code("PROG").name("P")
                .courseIds(List.of("PRF192")).build();
        when(service.create(any(), eq("senior-1"))).thenReturn(SubjectGroup.builder().id("g1").build());

        var response = controller.create(request, new UsernamePasswordAuthenticationToken(
                "senior-1", null, List.of(new SimpleGrantedAuthority("ROLE_SENIOR_MENTOR"))));

        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        verify(service).create(request, "senior-1");
    }

    @Test
    void validationErrorIs400AndMissingGroupIs404() {
        when(service.update(eq("g1"), any(), any())).thenThrow(new IllegalArgumentException("bad"));
        doThrow(new NoSuchElementException("missing")).when(service).delete("nope");
        when(service.statistics(eq("nope"), any(), any())).thenThrow(new NoSuchElementException("missing"));

        assertEquals(HttpStatus.BAD_REQUEST,
                controller.update("g1", new SubjectGroupRequest(), null).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, controller.delete("nope").getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, controller.statistics("nope", null, null).getStatusCode());
    }
}
