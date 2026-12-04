package com.ragapi.repository;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;

import java.time.LocalDateTime;

/** Real activity of one conversation: student turns and its first/last message time. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ConversationActivity {
    @Id
    private String conversationId;
    private long studentTurns;
    private long messages;
    private LocalDateTime firstAt;
    private LocalDateTime lastAt;
}
