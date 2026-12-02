package com.ajay.blindchess.listener;

import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel;
import net.dv8tion.jda.api.events.interaction.component.GenericComponentInteractionCreateEvent;
import net.dv8tion.jda.api.interactions.InteractionHook;
import net.dv8tion.jda.api.requests.RestAction;
import net.dv8tion.jda.api.utils.FileUpload;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Consumer;

record GameMessage(String content, List<FileUpload> files) {

    private static final Logger LOGGER = LoggerFactory.getLogger(GameMessage.class);

    static GameMessage from(String text) {
        if (text.length() <= Message.MAX_CONTENT_LENGTH) {
            return new GameMessage(text, List.of());
        }

        String attachmentNote = "\n\nThe full game summary is attached.";
        int maxHeadlineLength = Message.MAX_CONTENT_LENGTH - attachmentNote.length();
        int historyStart = text.indexOf("\n**Moves**");
        int end = historyStart >= 0 ? Math.min(historyStart, maxHeadlineLength) : maxHeadlineLength;
        // Avoid cutting a Unicode surrogate pair in half.
        if (end > 0 && Character.isHighSurrogate(text.charAt(end - 1))) {
            end--;
        }
        return new GameMessage(
                text.substring(0, end).stripTrailing() + attachmentNote,
                List.of(FileUpload.fromData(text.getBytes(StandardCharsets.UTF_8), "game-summary.txt"))
        );
    }

    RestAction<Message> edit(InteractionHook hook) {
        return hook.editOriginal(content).setComponents().setFiles(files);
    }

    RestAction<Message> send(MessageChannel channel) {
        return channel.sendMessage(content).setFiles(files);
    }

    static void deferEdit(GenericComponentInteractionCreateEvent event, Consumer<InteractionHook> action) {
        event.deferEdit().queue(hook -> {
            try {
                action.accept(hook);
            } catch (RuntimeException failure) {
                LOGGER.error("Failed to complete a game interaction in channel {}.", event.getChannel().getId(), failure);
                hook.editOriginal("❌ Could not complete the game action. Check the game state before retrying.")
                        .setComponents()
                        .queue();
            }
        });
    }

    static void sendWithFinalBoard(RestAction<Message> summary, Runnable sendBoard) {
        summary.queue(ignored -> sendBoard.run(), failure -> {
            LOGGER.warn("Failed to publish a game summary.", failure);
            sendBoard.run();
        });
    }
}
