package com.ajay.blindchess.listener;

import com.ajay.blindchess.board.BoardRenderer;
import com.ajay.blindchess.game.GameManager;
import com.ajay.blindchess.game.GameSession;

import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.interactions.InteractionHook;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.utils.FileUpload;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public class ColorButtonListener extends ListenerAdapter {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(ColorButtonListener.class);

    private final Set<String> gamesBeingCreated = ConcurrentHashMap.newKeySet();

    @Override
    public void onButtonInteraction(
            ButtonInteractionEvent event
    ) {

        String componentId =
                event.getComponentId();

        // ======================================================
        // NOT A COLOUR BUTTON
        // ======================================================

        if (!componentId.startsWith("colour:")) {
            return;
        }

        String[] parts =
                componentId.split(":");

        if (parts.length != 4) {

            event.reply(
                            "❌ Invalid colour-selection interaction."
                    )
                    .setEphemeral(true)
                    .queue();

            return;
        }

        String colour =
                parts[1];

        String challengerId =
                parts[2];

        String opponentId =
                parts[3];

        // ======================================================
        // ONLY CHALLENGED PLAYER CAN CHOOSE
        // ======================================================

        if (!event.getUser()
                .getId()
                .equals(opponentId)) {

            event.reply(
                            "Only the challenged player can choose the colour."
                    )
                    .setEphemeral(true)
                    .queue();

            return;
        }

        // ======================================================
        // MUST BE INSIDE A SERVER
        // ======================================================

        Guild guild =
                event.getGuild();

        if (guild == null) {

            event.reply(
                            "❌ Blind Chess games can only be started inside a Discord server."
                    )
                    .setEphemeral(true)
                    .queue();

            return;
        }

        // ======================================================
        // DETERMINE COLOURS
        // ======================================================

        String whitePlayerId;
        String blackPlayerId;

        String extraMessage;

        switch (colour) {

            case "white" -> {

                whitePlayerId =
                        opponentId;

                blackPlayerId =
                        challengerId;

                extraMessage =
                        "";
            }

            case "black" -> {

                whitePlayerId =
                        challengerId;

                blackPlayerId =
                        opponentId;

                extraMessage =
                        "";
            }

            case "random" -> {

                boolean opponentGetsWhite =
                        ThreadLocalRandom.current()
                                .nextBoolean();

                if (opponentGetsWhite) {

                    whitePlayerId =
                            opponentId;

                    blackPlayerId =
                            challengerId;

                } else {

                    whitePlayerId =
                            challengerId;

                    blackPlayerId =
                            opponentId;
                }

                extraMessage =
                        "🎲 **Colours were randomly assigned!**\n\n";
            }

            default -> {

                event.reply(
                                "❌ Invalid colour selection."
                        )
                        .setEphemeral(true)
                        .queue();

                return;
            }
        }

        GameSession game = GameSession.fromChallenge(
                event.getMessageId(), event.getChannel().getId(), whitePlayerId, blackPlayerId
        );
        String gameId = game.getGameId();
        if (!gamesBeingCreated.add(gameId)) {
            replyAlreadyStarted(event);
            return;
        }
        if (GameManager.getInstance().getGame(gameId) != null) {
            gamesBeingCreated.remove(gameId);
            replyAlreadyStarted(event);
            return;
        }

        event.deferEdit().queue(
                hook -> beginGameCreation(hook, guild, game, extraMessage),
                failure -> {
                    gamesBeingCreated.remove(gameId);
                    LOGGER.error("Failed to acknowledge colour interaction in channel {}.", game.getChannelId(), failure);
                }
        );
    }

    private void replyAlreadyStarted(ButtonInteractionEvent event) {
        event.reply("A game is already being started or has already started for this challenge.")
                .setEphemeral(true)
                .queue();
    }

    private void beginGameCreation(InteractionHook hook, Guild guild, GameSession game, String extraMessage) {
        hook.editOriginal("♟️ Creating Blind Chess game...")
                .setComponents()
                .queue(ignored -> {
                    try {
                        createGame(hook, guild, game, extraMessage);
                    } catch (RuntimeException failure) {
                        LOGGER.error("Failed to create Game {}.", game.getShortGameId(), failure);
                        hook.editOriginal("❌ Could not start the game. Check your active games before trying again.")
                                .queue();
                    } finally {
                        gamesBeingCreated.remove(game.getGameId());
                    }
                }, failure -> {
                    gamesBeingCreated.remove(game.getGameId());
                    LOGGER.error("Failed to clear colour buttons in channel {}.", game.getChannelId(), failure);
                });
    }

    private void createGame(InteractionHook hook, Guild guild, GameSession gameSession, String extraMessage) {
        if (!GameManager.getInstance().addGame(gameSession)) {
            return;
        }

        String whitePlayerId = gameSession.getWhitePlayerId();
        String blackPlayerId = gameSession.getBlackPlayerId();
        LOGGER.info(
                "Game {} created between {} (White) and {} (Black) in channel {}.",
                gameSession.getShortGameId(),
                whitePlayerId,
                blackPlayerId,
                gameSession.getChannelId()
        );

        // ======================================================
        // RETRIEVE PLAYER NAMES ASYNCHRONOUSLY
        // ======================================================

        CompletableFuture<String> whiteNameFuture =
                retrievePlayerName(
                        guild,
                        whitePlayerId,
                        "White Player"
                );

        CompletableFuture<String> blackNameFuture =
                retrievePlayerName(
                        guild,
                        blackPlayerId,
                        "Black Player"
                );

        whiteNameFuture
                .thenCombine(
                        blackNameFuture,
                        PlayerNames::new
                )
                .thenAccept(
                        names ->
                                renderAndSendGame(
                                        hook,
                                        gameSession,
                                        whitePlayerId,
                                        blackPlayerId,
                                        names.whiteName(),
                                        names.blackName(),
                                        extraMessage
                                )
                )
                .exceptionally(error -> {

                    LOGGER.warn(
                            "Failed to prepare the starting board for Game {}. Retrying with fallback player names.",
                            gameSession.getShortGameId(),
                            error
                    );

                    /*
                     * Even if retrieving the display names fails,
                     * still show the game using fallback names.
                     */
                    renderAndSendGame(
                            hook,
                            gameSession,
                            whitePlayerId,
                            blackPlayerId,
                            "White Player",
                            "Black Player",
                            extraMessage
                    );

                    return null;
                });
    }

    // ==========================================================
    // RETRIEVE PLAYER NAME
    // ==========================================================

    private CompletableFuture<String> retrievePlayerName(
            Guild guild,
            String playerId,
            String fallbackName
    ) {

        /*
         * First check JDA's member cache.
         *
         * This costs no network request.
         */
        Member cachedMember =
                guild.getMemberById(
                        playerId
                );

        if (cachedMember != null) {

            return CompletableFuture.completedFuture(
                    cachedMember.getEffectiveName()
            );
        }

        /*
         * Not cached:
         *
         * retrieve asynchronously.
         *
         * NO .complete()
         */
        return guild.retrieveMemberById(
                        playerId
                )
                .submit()
                .thenApply(
                        Member::getEffectiveName
                )
                .exceptionally(
                        error -> fallbackName
                );
    }

    // ==========================================================
    // RENDER + SEND STARTING BOARD
    // ==========================================================

    private void renderAndSendGame(
            InteractionHook hook,
            GameSession gameSession,
            String whitePlayerId,
            String blackPlayerId,
            String whitePlayerName,
            String blackPlayerName,
            String extraMessage
    ) {

        try {

            byte[] boardImage =
                    BoardRenderer.renderBoard(
                            gameSession.getBoard(),
                            blackPlayerName,
                            whitePlayerName
                    );

            FileUpload file =
                    FileUpload.fromData(
                            boardImage,
                            "board-"
                                    + gameSession.getShortGameId()
                                    + ".png"
                    );

            hook.editOriginal(
                            "♟️ **Blind Chess Game**\n\n"
                                    + "🎮 Game: **"
                                    + gameSession.getShortGameId()
                                    + "**\n\n"
                                    + extraMessage
                                    + "⚫ Black: <@"
                                    + blackPlayerId
                                    + ">\n"
                                    + "⚪ White: <@"
                                    + whitePlayerId
                                    + ">\n\n"
                                    + "⚪ **White to move.**"
                    )
                    .setFiles(
                            file
                    )
                    .setComponents()
                    .queue(
                            ignored -> LOGGER.debug(
                                    "Sent starting board for Game {}.",
                                    gameSession.getShortGameId()
                            ),
                            error -> LOGGER.warn(
                                    "Failed to send starting board for Game {}.",
                                    gameSession.getShortGameId(),
                                    error
                            )
                    );

        } catch (Exception e) {

            LOGGER.error(
                    "Failed to render starting board for Game {}.",
                    gameSession.getShortGameId(),
                    e
            );

            /*
             * Board rendering failed, but the game itself exists.
             *
             * Don't leave the Discord message stuck at
             * "Creating game...".
             */
            hook.editOriginal(
                            "♟️ **Blind Chess Game**\n\n"
                                    + "🎮 Game: **"
                                    + gameSession.getShortGameId()
                                    + "**\n\n"
                                    + extraMessage
                                    + "⚫ Black: <@"
                                    + blackPlayerId
                                    + ">\n"
                                    + "⚪ White: <@"
                                    + whitePlayerId
                                    + ">\n\n"
                                    + "⚪ **White to move.**\n\n"
                                    + "⚠️ The starting-board image could not be rendered."
                    )
                    .setComponents()
                    .queue();
        }
    }

    // ==========================================================
    // PLAYER NAME PAIR
    // ==========================================================

    private record PlayerNames(
            String whiteName,
            String blackName
    ) {
    }
}
