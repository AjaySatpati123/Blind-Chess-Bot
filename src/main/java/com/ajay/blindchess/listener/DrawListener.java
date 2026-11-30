package com.ajay.blindchess.listener;

import com.ajay.blindchess.board.FinalBoardService;
import com.ajay.blindchess.game.GameManager;
import com.ajay.blindchess.game.GameSession;
import com.ajay.blindchess.game.PendingRequestManager;
import com.ajay.blindchess.game.PendingRequestManager.PendingRequest;
import com.ajay.blindchess.game.PendingRequestManager.RequestType;

import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.components.selections.StringSelectMenu;
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.StringSelectInteractionEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

public class DrawListener extends ListenerAdapter {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(DrawListener.class);

    // ==========================================================
    // /draw
    // ==========================================================

    @Override
    public void onSlashCommandInteraction(
            SlashCommandInteractionEvent event
    ) {

        if (!event.getName().equals("draw")) {
            return;
        }

        // ======================================================
        // SERVER ONLY
        // ======================================================

        if (!event.isFromGuild()) {

            event.reply(
                            "❌ `/draw` can only be used inside a Discord server."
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

            sendDrawOffer(
                    event,
                    game,
                    playerId
            );

            return;
        }

        // ======================================================
        // MULTIPLE ACTIVE GAMES
        // ======================================================

        StringSelectMenu.Builder menu =
                StringSelectMenu.create(
                                "draw-select:"
                                        + playerId
                        )
                        .setPlaceholder(
                                "Choose the game"
                        );

        int count = 0;

        for (GameSession game : games) {

            if (count >= 25) {
                break;
            }

            String opponentId =
                    getOpponentId(
                            game,
                            playerId
                    );

            String colour =
                    game.isWhite(playerId)
                            ? "White"
                            : "Black";

            String description =
                    colour
                            + " • Opponent: "
                            + opponentId;

            if (description.length() > 100) {

                description =
                        description.substring(
                                0,
                                100
                        );
            }

            menu.addOption(
                    "Game "
                            + game.getShortGameId(),
                    game.getGameId(),
                    description
            );

            count++;
        }

        event.reply(
                        "🤝 Choose the game where you want to offer a draw:"
                )
                .addComponents(
                        ActionRow.of(
                                menu.build()
                        )
                )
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
                "draw-select:"
        )) {

            return;
        }

        String playerId =
                componentId.substring(
                        "draw-select:".length()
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
        // CREATE PENDING DRAW REQUEST
        // ======================================================

        PendingRequest request =
                PendingRequestManager.createIfAbsent(
                        game.getGameId(),
                        RequestType.DRAW,
                        playerId,
                        opponentId
                );

        // ======================================================
        // DRAW ALREADY PENDING
        // ======================================================

        if (request == null) {

            event.editMessage(
                            "⏳ A draw offer is already pending for Game **"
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
                        "✅ Draw offer sent for Game **"
                                + game.getShortGameId()
                                + "**."
                )
                .setComponents()
                .queue(
                        ignored -> {

                            postDrawOffer(
                                    event.getChannel(),
                                    game,
                                    request
                            );
                        },
                        error -> {

                            /*
                             * The interaction failed.
                             *
                             * Remove pending state so the player
                             * can try /draw again.
                             */
                            PendingRequestManager.clear(
                                    game.getGameId(),
                                    RequestType.DRAW,
                                    request.requestId()
                            );
                            LOGGER.warn(
                                    "Failed to acknowledge the draw offer for Game {}.",
                                    game.getShortGameId(),
                                    error
                            );
                        }
                );
    }

    // ==========================================================
    // DRAW OFFER BUTTONS
    // ==========================================================

    @Override
    public void onButtonInteraction(
            ButtonInteractionEvent event
    ) {

        String componentId =
                event.getComponentId();

        if (!componentId.startsWith("draw-accept:")
                && !componentId.startsWith(
                "draw-decline:"
        )) {

            return;
        }

        /*
         * Format:
         *
         * draw-accept:<requestId>:<gameId>
         *
         * draw-decline:<requestId>:<gameId>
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
        // FIND CURRENT PENDING REQUEST
        // ======================================================

        PendingRequest request =
                PendingRequestManager.get(
                        gameId,
                        RequestType.DRAW
                );

        // ======================================================
        // OLD / STALE BUTTON
        // ======================================================

        if (request == null
                || !request.requestId()
                .equals(requestId)) {

            event.editMessage(
                            "⌛ This draw offer is no longer active."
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
                            "❌ Only the other player can respond to this draw offer."
                    )
                    .setEphemeral(true)
                    .queue();

            return;
        }

        GameSession game =
                GameManager.getInstance()
                        .getGame(gameId);

        // ======================================================
        // GAME NO LONGER EXISTS
        // ======================================================

        if (game == null) {

            PendingRequestManager.clear(
                    gameId,
                    RequestType.DRAW,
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
                    RequestType.DRAW,
                    requestId
            );

            event.editMessage(
                            "❌ This draw offer is no longer valid."
                    )
                    .setComponents()
                    .queue();

            return;
        }

        // ======================================================
        // CONSUME REQUEST
        // ======================================================

        /*
         * This atomically removes the pending offer.
         *
         * If two clicks somehow arrive simultaneously,
         * only one can successfully consume it.
         */
        request =
                PendingRequestManager.consume(
                        gameId,
                        RequestType.DRAW,
                        requestId
                );

        if (request == null) {

            event.editMessage(
                            "⌛ This draw offer has already been handled."
                    )
                    .setComponents()
                    .queue();

            return;
        }

        // ======================================================
        // DECLINE DRAW
        // ======================================================

        if (action.equals(
                "draw-decline"
        )) {

            event.editMessage(
                            "▶️ <@"
                                    + request.opponentId()
                                    + "> declined the draw offer.\n"
                                    + "Game **"
                                    + game.getShortGameId()
                                    + "** continues."
                    )
                    .setComponents()
                    .queue();

            return;
        }

        // ======================================================
        // ACCEPT DRAW
        // ======================================================

        boolean drawAccepted;

        /*
         * MoveService also synchronizes on the same
         * GameSession object.
         *
         * This prevents:
         *
         * move + draw acceptance
         *
         * from modifying the game simultaneously.
         */
        synchronized (game) {

            // Re-check inside the lock
            if (!game.isActive()) {

                drawAccepted =
                        false;

            } else {

                game.finishGame(
                        0.5,
                        0.5,
                        "Draw Agreement"
                );

                drawAccepted =
                        true;
            }
        }

        // ======================================================
        // GAME ENDED BEFORE DRAW WAS ACCEPTED
        // ======================================================

        if (!drawAccepted) {

            PendingRequestManager.clearForGame(
                    game.getGameId()
            );

            event.editMessage(
                            "❌ This game has already finished."
                    )
                    .setComponents()
                    .queue();

            return;
        }

        // ======================================================
        // REMOVE ALL PENDING REQUESTS FOR FINISHED GAME
        // ======================================================

        /*
         * This also removes a pending cancellation
         * request if one exists.
         */
        PendingRequestManager.clearForGame(
                game.getGameId()
        );

        // ======================================================
        // PERSIST FINISHED GAME
        // ======================================================

        /*
         * Save OUTSIDE synchronized(game).
         */
        GameManager.getInstance()
                .saveNow();

        // ======================================================
        // DRAW RESULT
        // ======================================================

        event.editMessage(
                        "🤝 **Game "
                                + game.getShortGameId()
                                + " — Draw Agreed**\n\n"

                                + getResultText(
                                game
                        )

                                + "\n\n"

                                + "**Moves**\n```"
                                + game.getFormattedMoveHistory()
                                + "```\n"

                                + getRevealHistoryText(
                                game
                        )
                )
                .setComponents()
                .queue(
                        ignored -> {

                            // ==================================
                            // FINAL BOARD
                            // ==================================

                            FinalBoardService.sendFinalBoard(
                                    event.getChannel(),
                                    event.getGuild(),
                                    game
                            );
                        }
                );
    }

    // ==========================================================
    // SEND DRAW OFFER
    // SINGLE-GAME VERSION
    // ==========================================================

    private void sendDrawOffer(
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
                        RequestType.DRAW,
                        playerId,
                        opponentId
                );

        // ======================================================
        // DRAW ALREADY PENDING
        // ======================================================

        if (request == null) {

            event.reply(
                            "⏳ A draw offer is already pending for Game **"
                                    + game.getShortGameId()
                                    + "**."
                    )
                    .setEphemeral(true)
                    .queue();

            return;
        }

        // ======================================================
        // ACKNOWLEDGE SLASH COMMAND
        // ======================================================

        event.reply(
                        "✅ Draw offer sent for Game **"
                                + game.getShortGameId()
                                + "**."
                )
                .setEphemeral(true)
                .queue(
                        ignored -> {

                            postDrawOffer(
                                    event.getChannel(),
                                    game,
                                    request
                            );
                        },
                        error -> {

                            /*
                             * Reply failed.
                             *
                             * Don't leave the game stuck with
                             * a pending draw request.
                             */
                            PendingRequestManager.clear(
                                    game.getGameId(),
                                    RequestType.DRAW,
                                    request.requestId()
                            );
                            LOGGER.warn(
                                    "Failed to acknowledge the draw game selection for Game {}.",
                                    game.getShortGameId(),
                                    error
                            );
                        }
                );
    }

    // ==========================================================
    // POST PUBLIC DRAW OFFER
    // ==========================================================

    private void postDrawOffer(
            MessageChannel channel,
            GameSession game,
            PendingRequest request
    ) {

        String acceptId =
                "draw-accept:"
                        + request.requestId()
                        + ":"
                        + game.getGameId();

        String declineId =
                "draw-decline:"
                        + request.requestId()
                        + ":"
                        + game.getGameId();

        channel.sendMessage(
                        "🤝 <@"
                                + request.requesterId()
                                + "> offered a draw in Game **"
                                + game.getShortGameId()
                                + "**.\n\n"

                                + "<@"
                                + request.opponentId()
                                + ">, do you accept?"
                )
                .addComponents(
                        ActionRow.of(

                                Button.success(
                                        acceptId,
                                        "Accept Draw"
                                ),

                                Button.secondary(
                                        declineId,
                                        "Decline Draw"
                                )
                        )
                )
                .queue(
                        ignored -> {
                            // Draw offer posted successfully.
                        },
                        error -> {

                            /*
                             * Discord failed to post the buttons.
                             *
                             * Clear pending state.
                             */
                            PendingRequestManager.clear(
                                    game.getGameId(),
                                    RequestType.DRAW,
                                    request.requestId()
                            );
                            LOGGER.warn(
                                    "Failed to post the draw offer for Game {}.",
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
    // RESULT TEXT
    // ==========================================================

    private String getResultText(
            GameSession game
    ) {

        return "<@"
                + game.getWhitePlayerId()
                + "> : "
                + formatScore(
                game.getWhiteScore()
        )

                + "\n"

                + "<@"
                + game.getBlackPlayerId()
                + "> : "
                + formatScore(
                game.getBlackScore()
        );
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

    // ==========================================================
    // SCORE FORMAT
    // ==========================================================

    private String formatScore(
            double score
    ) {

        if (score == 1) {
            return "1";
        }

        if (score == 0) {
            return "0";
        }

        return "0.5";
    }
}
