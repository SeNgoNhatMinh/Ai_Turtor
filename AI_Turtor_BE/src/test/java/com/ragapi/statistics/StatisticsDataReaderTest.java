package com.ragapi.statistics;

import com.ragapi.entity.AiConversation;
import com.ragapi.entity.AiMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Reads of a whole collection are shared for a short time; reads of one course or student are not. */
class StatisticsDataReaderTest {

    private final MongoTemplate mongoTemplate = mock(MongoTemplate.class);
    private final StatisticsDataReader reader = new StatisticsDataReader(mongoTemplate);

    @AfterEach
    void tearDown() {
        reader.stop();
    }

    @Test
    void wholeCollectionIsReadOnceForRequestsCloseTogether() throws Exception {
        when(mongoTemplate.find(any(Query.class), eq(AiConversation.class))).thenReturn(List.of(
                AiConversation.builder().id("c1").userId("s1").courseId("PRF192").build()));

        // Two requests at the same moment and one just after: one read.
        CompletableFuture<List<AiConversation>> first = CompletableFuture.supplyAsync(() -> reader.conversations(null, null));
        CompletableFuture<List<AiConversation>> second = CompletableFuture.supplyAsync(() -> reader.conversations(null, null));
        assertEquals(1, first.get().size());
        assertEquals(1, second.get().size());
        assertEquals(1, reader.conversations(null, null).size());
        verify(mongoTemplate, times(1)).find(any(Query.class), eq(AiConversation.class));

        // One student: read each time.
        reader.conversations(null, "s1");
        reader.conversations(null, "s1");
        verify(mongoTemplate, times(3)).find(any(Query.class), eq(AiConversation.class));
        // The shared list cannot be changed by a caller.
        assertThrows(UnsupportedOperationException.class, () -> reader.conversations(null, null).clear());
    }

    @Test
    void manyConversationsTakeTheirMessagesFromOneSharedRead() {
        when(mongoTemplate.find(any(Query.class), eq(AiMessage.class))).thenReturn(List.of(
                AiMessage.builder().conversationId("c1").role("STUDENT").build(),
                AiMessage.builder().conversationId("other").role("STUDENT").build()));
        Set<String> many = IntStream.range(0, 150).mapToObj(i -> "c" + i).collect(java.util.stream.Collectors.toSet());

        assertEquals(List.of("c1"), reader.messages(many).stream().map(AiMessage::getConversationId).toList());
        assertEquals(1, reader.messages(many).size());
        verify(mongoTemplate, times(1)).find(any(Query.class), eq(AiMessage.class));

        // A few conversations (one student): asked directly.
        reader.messages(List.of("c1"));
        verify(mongoTemplate, times(2)).find(any(Query.class), eq(AiMessage.class));
    }

    @Test
    void aFailedReadIsTriedAgain() {
        when(mongoTemplate.find(any(Query.class), eq(AiConversation.class)))
                .thenThrow(new IllegalStateException("network"))
                .thenReturn(List.of());
        assertThrows(IllegalStateException.class, () -> reader.conversations(null, null));
        assertEquals(0, reader.conversations(null, null).size());
    }
}
