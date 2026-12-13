package com.ragapi.harness.turn;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Stored form of {@link LearnerTurnState}: one document per conversation, keyed by conversation id. */
@Document(collection = LearnerTurnStateDocument.COLLECTION)
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LearnerTurnStateDocument {

    public static final String COLLECTION = "harness_turn_states";

    @Id
    private String conversationId;
    private long version;
    private String lastTurnId;
    private long lastTurnBaseVersion;
    private Instant lastTurnPlannedAt;
    private String lastAction;
    private String lastConcept;
    private List<Item> openItems;
    private int openItemsAskedAtTurn;
    private WrongAnswer lastObservedError;
    private int lastObservedErrorAtTurn;
    private int hintLevel;
    private int turnCount;
    private List<String> appliedTurnIds;
    private List<String> appliedAttemptIds;
    private Instant updatedAt;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Item {
        private String kind;
        private String itemId;
        private String messageId;
        private int itemIndex;
        private String concept;
        private long askedAtVersion;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class WrongAnswer {
        private String attemptId;
        private String messageId;
        private int itemIndex;
        private String selectedKey;
        private String correctKey;
        private String selectedOption;
        private String correctOption;
        private String concept;
    }

    static LearnerTurnStateDocument from(String conversationId, LearnerTurnState state) {
        List<Item> items = new ArrayList<>();
        for (PendingItem item : state.openItems()) {
            items.add(new Item(item.kind().name(), item.itemId(), item.messageId(), item.itemIndex(),
                    item.concept(), item.askedAtVersion()));
        }
        ObservedError error = state.lastObservedError();
        return new LearnerTurnStateDocument(
                conversationId,
                state.version(),
                state.lastTurnId(),
                state.lastTurnBaseVersion(),
                state.lastTurnPlannedAt(),
                state.lastAction() == null ? null : state.lastAction().name(),
                state.lastConcept(),
                items,
                state.openItemsAskedAtTurn(),
                error == null ? null : new WrongAnswer(error.attemptId(), error.messageId(), error.itemIndex(),
                        error.selectedKey(), error.correctKey(), error.selectedOption(), error.correctOption(),
                        error.concept()),
                state.lastObservedErrorAtTurn(),
                state.hintLevel(),
                state.turnCount(),
                new ArrayList<>(state.appliedTurnIds()),
                new ArrayList<>(state.appliedAttemptIds()),
                state.updatedAt());
    }

    LearnerTurnState toState() {
        List<PendingItem> items = new ArrayList<>();
        if (openItems != null) {
            for (Item item : openItems) {
                PendingItem.Kind kind = kindOf(item.getKind());
                if (kind != null && item.getItemId() != null) {
                    items.add(new PendingItem(kind, item.getItemId(), item.getMessageId(), item.getItemIndex(),
                            item.getConcept(), item.getAskedAtVersion()));
                }
            }
        }
        ObservedError error = lastObservedError == null ? null : new ObservedError(
                lastObservedError.getAttemptId(), lastObservedError.getMessageId(), lastObservedError.getItemIndex(),
                lastObservedError.getSelectedKey(), lastObservedError.getCorrectKey(),
                lastObservedError.getSelectedOption(), lastObservedError.getCorrectOption(),
                lastObservedError.getConcept());
        return new LearnerTurnState(conversationId, version, lastTurnId, lastTurnBaseVersion, lastTurnPlannedAt,
                actionOf(lastAction), lastConcept, items, openItemsAskedAtTurn, error, lastObservedErrorAtTurn,
                hintLevel, turnCount, appliedTurnIds, appliedAttemptIds, updatedAt);
    }

    private static PendingItem.Kind kindOf(String value) {
        try {
            return value == null ? null : PendingItem.Kind.valueOf(value);
        } catch (IllegalArgumentException unknown) {
            return null;
        }
    }

    private static TutorAction actionOf(String value) {
        try {
            return value == null ? null : TutorAction.valueOf(value);
        } catch (IllegalArgumentException unknown) {
            return null;
        }
    }
}
