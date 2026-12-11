package com.ragapi.harness.routing;

import com.ragapi.config.RagTraceFilter;
import com.ragapi.service.llm.EmbeddingService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * One student question is one trace. A call without X-Trace-Id logged its route under one random
 * id and its answer under another, so the admin trace of the answer showed no student, course or
 * route.
 */
class TutorQueryTraceIdTest {

    private record Ids(String routeLog, String generation, String response) {
    }

    private static Ids idsOfOneRequest(String header) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/ai/query");
        if (header != null) {
            request.addHeader(RagTraceFilter.TRACE_HEADER, header);
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> routeLog = new AtomicReference<>();
        AtomicReference<String> generation = new AtomicReference<>();
        new RagTraceFilter(mock(EmbeddingService.class)).doFilter(request, response, (req, res) -> {
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes((HttpServletRequest) req));
            try {
                generation.set(TutorQueryService.resolveGenerationTraceId(null, (HttpServletRequest) req));
                routeLog.set(new TutorQueryTurn(null).currentTraceId());
            } finally {
                RequestContextHolder.resetRequestAttributes();
            }
        });
        return new Ids(routeLog.get(), generation.get(), response.getHeader(RagTraceFilter.TRACE_HEADER));
    }

    @Test
    void aRequestWithoutATraceHeaderIsLoggedAndAnsweredUnderTheIdItIsGiven() throws Exception {
        Ids ids = idsOfOneRequest(null);

        assertThat(ids.response()).isNotBlank();
        assertThat(ids.generation()).isEqualTo(ids.response());
        assertThat(ids.routeLog()).isEqualTo(ids.response());
    }

    @Test
    void theClientTraceIdIsKeptForTheWholeRequest() throws Exception {
        Ids ids = idsOfOneRequest("n8n-run-42");

        assertThat(ids).isEqualTo(new Ids("n8n-run-42", "n8n-run-42", "n8n-run-42"));
    }

    @Test
    void anInvalidTraceHeaderIsReplacedOnceForTheWholeRequest() throws Exception {
        Ids ids = idsOfOneRequest("not a valid id!");

        assertThat(ids.response()).isNotEqualTo("not a valid id!");
        assertThat(ids.generation()).isEqualTo(ids.response());
        assertThat(ids.routeLog()).isEqualTo(ids.response());
    }

    @Test
    void theRouteLogUsesTheIdTheAnswerIsBoundTo() {
        TutorQueryTurn turn = new TutorQueryTurn(null);
        turn.generationTraceId = "bound-trace";

        assertThat(turn.currentTraceId()).isEqualTo("bound-trace");
        assertThat(TutorQueryService.resolveGenerationTraceId(null, null)).isEmpty();
    }
}
