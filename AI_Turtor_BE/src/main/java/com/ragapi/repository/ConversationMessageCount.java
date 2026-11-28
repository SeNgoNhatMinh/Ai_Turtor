package com.ragapi.repository;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;

/** One row of a "messages per conversation" aggregation: {@code _id} is the conversation id. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ConversationMessageCount {
    @Id
    private String conversationId;
    private long count;
}
