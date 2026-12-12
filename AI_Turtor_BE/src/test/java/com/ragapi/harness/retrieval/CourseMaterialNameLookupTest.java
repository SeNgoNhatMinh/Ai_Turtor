package com.ragapi.harness.retrieval;

import com.ragapi.entity.CourseMaterial;
import com.ragapi.service.course.gateway.CourseMaterialStoreGateway;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CourseMaterialNameLookupTest {

    @Test
    void findsCodeLikeNamesOnly() {
        assertEquals(List.of("doFetch"), CourseMaterialNameLookup.codeNames("Phương thức doFetch() trong Servlet dùng để làm gì?"));
        assertEquals(List.of("ServletRoute"), CourseMaterialNameLookup.codeNames("Annotation @ServletRoute dùng thế nào?"));
        assertEquals(List.of("jsp:loop"), CourseMaterialNameLookup.codeNames("Thẻ <jsp:loop> dùng ra sao?"));
        assertEquals(List.of("HttpSessionCacheManager"),
                CourseMaterialNameLookup.codeNames("Giải thích interface HttpSessionCacheManager"));
        assertTrue(CourseMaterialNameLookup.codeNames("Kubernetes là gì? Servlet là gì?").isEmpty());
    }

    @Test
    void reportsOnlyNamesNoMaterialContains() {
        CourseMaterialStoreGateway store = mock(CourseMaterialStoreGateway.class);
        CourseMaterial book = new CourseMaterial();
        book.setContent("The HttpServlet class has doGet() and doPost(). Use RequestDispatcher.forward.");
        when(store.findByCourseId("PRJ301")).thenReturn(List.of(book));
        CourseMaterialNameLookup lookup = new CourseMaterialNameLookup(store);

        assertEquals(List.of("doFetch"), lookup.namesMissingFromCourse("PRJ301", null, "doFetch() khác doGet() thế nào?"));
        assertTrue(lookup.namesMissingFromCourse("PRJ301", null, "doPost() dùng khi nào?").isEmpty());
    }

    @Test
    void withoutMaterialNothingIsReportedMissing() {
        CourseMaterialStoreGateway store = mock(CourseMaterialStoreGateway.class);
        when(store.findByCourseId("PRJ301")).thenReturn(List.of());

        assertTrue(new CourseMaterialNameLookup(store).namesMissingFromCourse("PRJ301", null, "doFetch() là gì").isEmpty());
    }
}
