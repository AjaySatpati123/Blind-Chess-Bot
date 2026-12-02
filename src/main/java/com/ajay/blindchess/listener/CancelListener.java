package com.ajay.blindchess.listener;

import com.ajay.blindchess.game.GameManager;
import com.ajay.blindchess.game.GameSession;
import com.ajay.blindchess.game.PendingRequestManager;
import com.ajay.blindchess.game.PendingRequestManager.PendingRequest;
import com.ajay.blindchess.game.PendingRequestManager.RequestType;

import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.StringSelectInteractionEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.InteractionHook;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

public class CancelListener extends ListenerAdapter {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(CancelListener.class);

    // ==========================================================
    // /cancel
    // ==========================================================

    @Override
    public void onSlashCommandInteraction(
            SlashCommandInteractionEvent event
    ) {

        if (!event.getName().equals("cancel")) {
            return;
        }

        // ======================================================
        // SERVER ONLY
        // ======================================================

        if (!event.isFromGuild()) {

            event.reply(
                            "❌ `/cancel` can only be used inside a Discord server."
                    )
                    .setEphemeral(true)
                    .queue();

            return;
        }

        String playerId =
                event.getUser().getId();

        String channelId =
                event.getChannel().getId();

        List<GameSession> games =
                GameManager.getInstance()
                        .getActiveGamesForPlayerInChannel(
                                playerId,
                                channelId
                        );

        // ======================================================
        // NO ACTIVE GAMES
        // ======================================================

        if (games.isEmpty()) {

            event.reply(
                            "❌ You have no active games in this channel."
                    )
                    .setEphemeral(true)
                    .queue();

            return;
        }

        // ======================================================
        // ONLY ONE ACTIVE GAME
        // ======================================================

        if (games.size() == 1) {

            GameSession game =
                    games.getFirst();

            sendCancelRequest(
                    event,
                    game,
                    playerId
            );

            return;
        }

        // ======================================================
        // MULTIPLE ACTIVE GAMES
        // ======================================================

        event.reply(
                        "❌ Choose the game you want to request cancellation for:"
                )
                .addComponents(GameMenus.page(games, playerId, "cancel-select:" + playerId, "Choose the game", 0))
                .setEphemeral(true)
                .queue();
    }

    // ==========================================================
    // MULTI-GAME SELECTOR
    // ==========================================================

    @Override
    public void onStringSelectInteraction(
            StringSelectInteractionEvent event
    ) {

        String componentId =
                event.getComponentId();

        if (!componentId.startsWith(
                "cancel-select:"
        )) {

            return;
        }

        String playerId =
                componentId.substring(
                        "cancel-select:".length()
                );

        // ======================================================
        // ONLY SELECTOR OWNER
        // ======================================================

        if (!event.getUser()
                .getId()
                .equals(playerId)) {

            event.reply(
                            "❌ This selector belongs to another player."
                    )
                    .setEphemeral(true)
                    .queue();

            return;
        }

        String gameId =
                event.getValues()
                        .getFirst();
        if (GameMenus.navigate(event, playerId, gameId)) {
            return;
        }

        GameSession game =
                GameManager.getInstance()
                        .getGame(gameId);

        // ======================================================
        // RE-CHECK GAME
        // ======================================================

        if (game == null
                || !game.isActive()) {

            event.editMessage(
                            "❌ That game has already finished."
                    )
                    .setComponents()
                    .queue();

            return;
        }

        // ======================================================
        // VERIFY PLAYER
        // ======================================================

        if (!game.hasPlayer(
                playerId
        )) {

            event.reply(
                            "❌ You are not a player in this game."
                    )
                    .setEphemeral(true)
                    .queue();

            return;
        }

        // ======================================================
        // VERIFY CHANNEL
        // ======================================================

        if (!game.getChannelId()
                .equals(
                        event.getChannel()
                                .getId()
                )) {

            event.reply(
                            "❌ That game does not belong to this channel."
                    )
                    .setEphemeral(true)
                    .queue();

            return;
        }

        String opponentId =
                getOpponentId(
                        game,
                        playerId
                );

        // ======================================================
        // CREATE PENDING CANCEL REQUEST
        // ======================================================

        PendingRequest request =
                PendingRequestManager.createIfAbsent(
                        game.getGameId(),
                        RequestType.CANCEL,
                        playerId,
                        opponentId
                );

        // ======================================================
        // CANCEL ALREADY PENDING
        // ======================================================

        if (request == null) {

            event.editMessage(
                            "⏳ A cancellation request is already pending for Game **"
                                    + game.getShortGameId()
                                    + "**."
                    )
                    .setComponents()
                    .queue();

            return;
        }

        // ======================================================
        // ACKNOWLEDGE SELECTOR
        // ======================================================

        event.editMessage(
                        "✅ Cancellation request sent for Game **"
                                + game.getShortGameId()
                                + "**."
                )
                .setComponents()
                .queue(
                        ignored -> {

                            postCancelRequest(
                                    event.getChannel(),
                                    game,
                                    request
                            );
                        },
                        error -> {

                            PendingRequestManager.clear(
                                    game.getGameId(),
                                    RequestType.CANCEL,
                                    request.requestId()
                            );
                            LOGGER.warn(
                                    "Failed to acknowledge the cancellation request for Game {}.",
                                    game.getShortGameId(),
                                    error
                            );
                        }
                );
    }

    // ==========================================================
    // CANCEL BUTTONS
    // ==========================================================

    @Override
    public void onButtonInteraction(
            ButtonInteractionEvent event
    ) {

        String componentId =
                event.getComponentId();

        if (!componentId.startsWith("cancel-accept:")
                && !componentId.startsWith(
                "cancel-reject:"
        )) {

            return;
        }

        /*
         * Format:
         *
         * cancel-accept:<requestId>:<gameId>
         *
         * cancel-reject:<requestId>:<gameId>
         */
        String[] parts =
                componentId.split(
                        ":",
                        3
                );

        if (parts.length != 3) {
            return;
        }

        String action =
                parts[0];

        String requestId =
                parts[1];

        String gameId =
                parts[2];

        // ======================================================
        // FIND CURRENT REQUEST
        // ======================================================

        PendingRequest request =
                PendingRequestManager.get(
                        gameId,
                        RequestType.CANCEL
                );

        // ======================================================
        // OLD / STALE BUTTON
        // ======================================================

        if (request == null
                || !request.requestId()
                .equals(requestId)) {

            event.editMessage(
                            "⌛ This cancellation request is no longer active."
                    )
                    .setComponents()
                    .queue();

            return;
        }

        // ======================================================
        // ONLY OPPONENT CAN RESPOND
        // ======================================================

        if (!event.getUser()
                .getId()
                .equals(
                        request.opponentId()
                )) {

            event.reply(
                            "❌ Only the other player can respond to this cancellation request."
                    )
                    .setEphemeral(true)
                    .queue();

            return;
        }

        GameSession game =
                GameManager.getInstance()
                        .getGame(gameId);

        // ======================================================
        // GAME MISSING
        // ======================================================

        if (game == null) {

            PendingRequestManager.clear(
                    gameId,
                    RequestType.CANCEL,
                    requestId
            );

            event.editMessage(
                            "❌ This game no longer exists."
                    )
                    .setComponents()
                    .queue();

            return;
        }

        // ======================================================
        // GAME ALREADY FINISHED
        // ======================================================

        if (!game.isActive()) {

            PendingRequestManager.clearForGame(
                    gameId
            );

            event.editMessage(
                            "❌ This game has already finished."
                    )
                    .setComponents()
                    .queue();

            return;
        }

        // ======================================================
        // VERIFY REQUEST PLAYERS
        // ======================================================

        if (!game.hasPlayer(
                request.requesterId()
        )
                || !game.hasPlayer(
                request.opponentId()
        )) {

            PendingRequestManager.clear(
                    gameId,
                    RequestType.CANCEL,
                    requestId
            );

            event.editMessage(
                            "❌ This cancellation request is no longer valid."
                    )
                    .setComponents()
                    .queue();

            return;
        }

        GameMessage.deferEdit(event, hook -> respondToCancellation(hook, game, request, action));
    }

    private void respondToCancellation(
            InteractionHook hook, GameSession game, PendingRequest request, String action
    ) {
        if (PendingRequestManager.consume(game.getGameId(), RequestType.CANCEL, request.requestId()) == null) {
            hook.sendMessage("⌛ This cancellation request has already been handled.")
                    .setEphemeral(true)
                    .queue();
            return;
        }

        if (action.equals(
                "cancel-reject"
        )) {

            hook.editOriginal(
                            "▶️ <@"
                                    + request.opponentId()
                                    + "> declined the cancellation request.\n"
                                    + "Game **"
                                    + game.getShortGameId()
                                    + "** continues."
                    )
                    .setComponents()
                    .queue();

            return;
        }

        boolean cancelled;

        /*
         * MoveService also synchronizes on the
         * same GameSession object.
         *
         * This prevents a move and a cancellation
         * from changing the game simultaneously.
         */
        synchronized (game) {

            if (!game.isActive()) {

                cancelled =
                        false;

            } else {

                game.endGame();

                cancelled =
                        true;
            }
        }

        // ======================================================
        // GAME ENDED FIRST
        // ======================================================

        if (!cancelled) {

            PendingRequestManager.clearForGame(
                    game.getGameId()
            );

            hook.editOriginal(
                            "❌ This game has already finished."
                    )
                    .setComponents()
                    .queue();

            return;
        }

        // ======================================================
        // CLEAR ALL PENDING REQUESTS
        // ======================================================

        /*
         * This also removes a pending draw request
         * for this game.
         */
        PendingRequestManager.clearForGame(
                game.getGameId()
        );

        // ======================================================
        // SAVE CANCELLED STATE
        // ======================================================

        GameManager.getInstance()
                .saveNow();

        // ======================================================
        // RESULT
        // ======================================================

        GameMessage summary = GameMessage.from(
                        "❌ **Game "
                                + game.getShortGameId()
                                + " cancelled**\n\n"

                                + "<@"
                                + request.requesterId()
                                + "> and <@"
                                + request.opponentId()
                                + "> agreed to cancel the game.\n\n"

                                + "**Moves**\n```"
                                + game.getFormattedMoveHistory()
                                + "```\n"

                                + getRevealHistoryText(
                                game
                        )
        );
        summary.edit(hook).queue();
    }

    // ==========================================================
    // SINGLE-GAME CANCEL REQUEST
    // ==========================================================

    private void sendCancelRequest(
            SlashCommandInteractionEvent event,
            GameSession game,
            String playerId
    ) {

        String opponentId =
                getOpponentId(
                        game,
                        playerId
                );

        PendingRequest request =
                PendingRequestManager.createIfAbsent(
                        game.getGameId(),
                        RequestType.CANCEL,
                        playerId,
                        opponentId
                );

        // ======================================================
        // ALREADY PENDING
        // ======================================================

        if (request == null) {

            event.reply(
                            "⏳ A cancellation request is already pending for Game **"
                                    + game.getShortGameId()
                                    + "**."
                    )
                    .setEphemeral(true)
                    .queue();

            return;
        }

        // ======================================================
        // ACKNOWLEDGE COMMAND
        // ======================================================

        event.reply(
                        "✅ Cancellation request sent for Game **"
                                + game.getShortGameId()
                                + "**."
                )
                .setEphemeral(true)
                .queue(
                        ignored -> {

                            postCancelRequest(
                                    event.getChannel(),
                                    game,
                                    request
                            );
                        },
                        error -> {

                            PendingRequestManager.clear(
                                    game.getGameId(),
                                    RequestType.CANCEL,
                                    request.requestId()
                            );
                            LOGGER.warn(
                                    "Failed to acknowledge the cancellation game selection for Game {}.",
                                    game.getShortGameId(),
                                    error
                            );
                        }
                );
    }

    // ==========================================================
    // POST PUBLIC CANCEL REQUEST
    // ==========================================================

    private void postCancelRequest(
            MessageChannel channel,
            GameSession game,
            PendingRequest request
    ) {

        String acceptId =
                "cancel-accept:"
                        + request.requestId()
                        + ":"
                        + game.getGameId();

        String rejectId =
                "cancel-reject:"
                        + request.requestId()
                        + ":"
                        + game.getGameId();

        channel.sendMessage(
                        "❌ <@"
                                + request.requesterId()
                                + "> wants to cancel Game **"
                                + game.getShortGameId()
                                + "**.\n\n"

                                + "<@"
                                + request.opponentId()
                                + ">, do you agree?"
                )
                .addComponents(
                        ActionRow.of(

                                Button.danger(
                                        acceptId,
                                        "Accept Cancel"
                                ),

                                Button.secondary(
                                        rejectId,
                                        "Keep Playing"
                                )
                        )
                )
                .queue(
                        ignored -> {
                            // Successfully posted.
                        },
                        error -> {

                            /*
                             * Posting failed, so allow the
                             * player to try /cancel again.
                             */
                            PendingRequestManager.clear(
                                    game.getGameId(),
                                    RequestType.CANCEL,
                                    request.requestId()
                            );
                            LOGGER.warn(
                                    "Failed to post the cancellation request for Game {}.",
                                    game.getShortGameId(),
                                    error
                            );
                        }
                );
    }

    // ==========================================================
    // GET OPPONENT
    // ==========================================================

    private String getOpponentId(
            GameSession game,
            String playerId
    ) {

        if (game.isWhite(
                playerId
        )) {

            return game.getBlackPlayerId();
        }

        return game.getWhitePlayerId();
    }

    // ==========================================================
    // BOARD REVEAL HISTORY
    // ==========================================================

    private String getRevealHistoryText(
            GameSession game
    ) {

        return "**Board Reveals**\n\n"

                + "<@"
                + game.getWhitePlayerId()
                + ">\n"

                + game.getFormattedShowBoardHistory(
                game.getWhitePlayerId()
        )

                + "\n\n"

                + "<@"
                + game.getBlackPlayerId()
                + ">\n"

                + game.getFormattedShowBoardHistory(
                game.getBlackPlayerId()
        );
    }
}
