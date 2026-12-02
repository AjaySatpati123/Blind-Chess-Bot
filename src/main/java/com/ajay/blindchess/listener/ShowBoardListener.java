package com.ajay.blindchess.listener;

import com.ajay.blindchess.board.BoardRenderer;
import com.ajay.blindchess.game.GameManager;
import com.ajay.blindchess.game.GameSession;
import com.ajay.blindchess.game.GameSession.BoardReveal;
import com.github.bhlangonijr.chesslib.Board;

import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.StringSelectInteractionEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.InteractionHook;
import net.dv8tion.jda.api.utils.FileUpload;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.concurrent.TimeUnit;

public class ShowBoardListener extends ListenerAdapter {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(ShowBoardListener.class);

    // ==========================================================
    // /showboard
    // ==========================================================

    @Override
    public void onSlashCommandInteraction(
            SlashCommandInteractionEvent event
    ) {

        if (!event.getName().equals("showboard")) {
            return;
        }

        if (!event.isFromGuild()) {

            event.reply(
                            "❌ `/showboard` can only be used inside a Discord server."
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

            showBoard(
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
                        "👁️ Choose which game you want to reveal:"
                )
                .addComponents(GameMenus.page(games, playerId, "showboard:" + playerId, "Choose the game to reveal", 0))
                .setEphemeral(true)
                .queue();
    }

    // ==========================================================
    // GAME SELECTOR
    // ==========================================================

    @Override
    public void onStringSelectInteraction(
            StringSelectInteractionEvent event
    ) {

        String componentId =
                event.getComponentId();

        if (!componentId.startsWith(
                "showboard:"
        )) {

            return;
        }

        String[] parts =
                componentId.split(":");

        if (parts.length != 2) {
            return;
        }

        String playerId =
                parts[1];

        // ======================================================
        // ONLY OWNER OF SELECTOR MAY USE IT
        // ======================================================

        if (!event.getUser()
                .getId()
                .equals(playerId)) {

            event.reply(
                            "This selector belongs to another player."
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

        showBoard(
                event,
                game,
                playerId
        );
    }

    // ==========================================================
    // SHOW BOARD
    // SLASH COMMAND VERSION
    // ==========================================================

    private void showBoard(SlashCommandInteractionEvent event, GameSession game, String playerId) {
        event.deferReply(true).queue(hook ->
                revealBoard(hook, event.getGuild(), event.getChannel(), game, playerId));
    }

    private void showBoard(StringSelectInteractionEvent event, GameSession game, String playerId) {
        event.deferEdit().queue(hook ->
                revealBoard(hook, event.getGuild(), event.getChannel(), game, playerId));
    }

    private void revealBoard(
            InteractionHook hook, Guild guild, MessageChannel channel, GameSession game, String playerId
    ) {
        BoardReveal reveal = game.captureBoardReveal();
        if (reveal == null) {
            hook.editOriginal("❌ This game has already finished.").setComponents().queue();
            return;
        }

        byte[] boardImage;
        try {
            boardImage = createBoardImage(guild, game, playerId, reveal.board());
        } catch (RuntimeException failure) {
            LOGGER.error("Failed to render the /showboard image for Game {}.", game.getShortGameId(), failure);
            hook.editOriginal("❌ Failed to render the board for Game **" + game.getShortGameId() + "**.")
                    .setComponents()
                    .queue();
            return;
        }

        hook.editOriginal("👁️ **Board Reveal** • Game **" + game.getShortGameId()
                        + "**\n\nThis board will disappear in **30 seconds**.")
                .setComponents()
                .setFiles(FileUpload.fromData(boardImage, "board-" + game.getShortGameId() + ".png"))
                .queue(ignored -> {
                    int count = game.recordShowBoard(playerId, reveal.ply());
                    hook.deleteOriginal().queueAfter(30, TimeUnit.SECONDS);
                    try {
                        GameManager.getInstance().saveNow();
                    } catch (RuntimeException failure) {
                        LOGGER.error("Failed to save a delivered board reveal for Game {}.", game.getShortGameId(), failure);
                    }
                    sendPublicRevealNotification(channel, game, playerId, count);
                }, failure -> {
                    LOGGER.error("Failed to display the /showboard image for Game {}.", game.getShortGameId(), failure);
                    hook.editOriginal("❌ Discord could not deliver the board image.").setComponents().queue();
                });
    }

    private byte[] createBoardImage(
            Guild guild,
            GameSession game,
            String playerId,
            Board board
    ) {

        String whiteName =
                "White Player";

        String blackName =
                "Black Player";

        // ======================================================
        // WHITE PLAYER NAME
        // ======================================================

        if (guild != null) {

            try {

                Member whiteMember =
                        guild.retrieveMemberById(
                                        game.getWhitePlayerId()
                                )
                                .complete();

                if (whiteMember != null) {

                    whiteName =
                            whiteMember.getEffectiveName();
                }

            } catch (Exception ignored) {

            }

            // ==================================================
            // BLACK PLAYER NAME
            // ==================================================

            try {

                Member blackMember =
                        guild.retrieveMemberById(
                                        game.getBlackPlayerId()
                                )
                                .complete();

                if (blackMember != null) {

                    blackName =
                            blackMember.getEffectiveName();
                }

            } catch (Exception ignored) {

            }
        }

        // ======================================================
        // PLAYER-RELATIVE ORIENTATION
        // ======================================================

        /*
         * White player:
         *
         *      Black
         *      board
         *      White
         *
         * Black player:
         *
         *      White
         *      board
         *      Black
         */
        boolean whiteAtBottom =
                game.isWhite(
                        playerId
                );

        return BoardRenderer.renderBoard(
                board,
                blackName,
                whiteName,
                whiteAtBottom
        );
    }

    // ==========================================================
    // PUBLIC REVEAL NOTIFICATION
    // ==========================================================

    private void sendPublicRevealNotification(
            MessageChannel channel,
            GameSession game,
            String playerId,
            int count
    ) {

        channel.sendMessage(
                        "👁️ <@"
                                + playerId
                                + "> revealed the board"
                                + " in Game **"
                                + game.getShortGameId()
                                + "**."
                                + " Reveal #"
                                + count
                                + "."
                )
                .queue();
    }
}
