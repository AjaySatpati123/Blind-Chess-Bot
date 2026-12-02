package com.ajay.blindchess.listener;

import net.dv8tion.jda.api.entities.Message;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class GameMessageTest {

    @Test
    void shouldAttachTheFullSummaryWhenTheHistoryExceedsTheMessageLimit() throws Exception {
        String text = "Game ended in checkmate.\n\n**Moves**\n" + "Nf3 Nf6 ".repeat(500);
        GameMessage message = GameMessage.from(text);

        assertTrue(message.content().startsWith("Game ended in checkmate."));
        assertTrue(message.content().length() <= Message.MAX_CONTENT_LENGTH);
        assertEquals(1, message.files().size());
        try (var attachment = message.files().getFirst()) {
            assertEquals("game-summary.txt", attachment.getName());
            assertEquals(text, new String(attachment.getData().readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    @Test
    void shouldKeepASummaryThatFitsInline() {
        String text = "x".repeat(Message.MAX_CONTENT_LENGTH);
        GameMessage message = GameMessage.from(text);
        assertEquals(text, message.content());
        assertTrue(message.files().isEmpty());
    }
}
