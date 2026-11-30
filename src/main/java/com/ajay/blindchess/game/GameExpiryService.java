package com.ajay.blindchess.game;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;

import java.util.ArrayList;
import java.util.List;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public final class GameExpiryService {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(GameExpiryService.class);

    // ==========================================================
    // DEFAULT SETTINGS
    // ==========================================================

    private static final long DEFAULT_TIMEOUT_HOURS =
            24L * 7L; // 7 days

    private static final long CHECK_INTERVAL_MINUTES =
            10L;

    private static final ScheduledExecutorService EXECUTOR =
            Executors.newSingleThreadScheduledExecutor(
                    runnable -> {

                        Thread thread =
                                new Thread(
                                        runnable,
                                        "blind-chess-expiry"
                                );

                        /*
                         * Daemon thread means this scheduler
                         * will not prevent the JVM from shutting down.
                         */
                        thread.setDaemon(
                                true
                        );

                        return thread;
                    }
            );

    private static volatile boolean started =
            false;

    private GameExpiryService() {
    }

    // ==========================================================
    // START
    // ==========================================================

    public static synchronized void start(
            JDA jda
    ) {

        if (started) {
            return;
        }

        started =
                true;

        long timeoutHours =
                getTimeoutHours();

        LOGGER.info(
                "Game expiry enabled. Timeout: {} hours.",
                timeoutHours
        );

        EXECUTOR.scheduleAtFixedRate(
                () -> {

                    // Expire abandoned active games
                    checkExpiredGames(
                            jda,
                            timeoutHours
                    );

                    // Archive old completed games
                    try {
                        GameArchiveService.cleanupOldCompletedGames();
                    } catch (Exception e) {
                        LOGGER.error("Failed during scheduled game archival.", e);
                    }
                },
                1,
                CHECK_INTERVAL_MINUTES,
                TimeUnit.MINUTES
        );
    }

    // ==========================================================
    // STOP
    // ==========================================================

    public static synchronized void stop() {

        if (!started) {
            return;
        }

        EXECUTOR.shutdown();

        started =
                false;

        LOGGER.info(
                "Game expiry service stopped."
        );
    }

    // ==========================================================
    // CHECK GAMES
    // ==========================================================

    private static void checkExpiredGames(
            JDA jda,
            long timeoutHours
    ) {

        try {

            long now =
                    System.currentTimeMillis();

            long timeoutMillis =
                    Duration.ofHours(
                                    timeoutHours
                            )
                            .toMillis();

            List<GameSession> expiredGames =
                    new ArrayList<>();

            List<GameSession> games =
                    GameManager.getInstance()
                            .getAllGames();

            for (GameSession game : games) {

                boolean expired =
                        false;

                /*
                 * MoveService also synchronizes on game.
                 *
                 * This prevents expiration from racing
                 * against a move, resignation, draw, etc.
                 */
                synchronized (game) {

                    if (!game.isActive()) {
                        continue;
                    }

                    long inactiveFor =
                            now
                                    - game.getLastActivityMillis();

                    if (inactiveFor
                            < timeoutMillis) {

                        continue;
                    }

                    game.abandonGame(
                            "Abandoned due to inactivity"
                    );

                    expired =
                            true;
                }

                if (expired) {

                    expiredGames.add(
                            game
                    );

                    /*
                     * Any old draw/cancel buttons should
                     * become invalid.
                     */
                    PendingRequestManager.clearForGame(
                            game.getGameId()
                    );
                }
            }

            // ==================================================
            // NOTHING EXPIRED
            // ==================================================

            if (expiredGames.isEmpty()) {
                return;
            }

            /*
             * Save once after processing all games,
             * and outside synchronized(game).
             */
            GameManager.getInstance()
                    .saveNow();

            // ==================================================
            // NOTIFY CHANNELS
            // ==================================================

            for (GameSession game :
                    expiredGames) {

                notifyChannel(
                        jda,
                        game,
                        timeoutHours
                );

                LOGGER.info(
                        "Expired inactive game {}.",
                        game.getShortGameId()
                );
            }

        } catch (Exception e) {

            /*
             * Scheduler must survive an unexpected error.
             *
             * Otherwise one exception could permanently
             * stop future expiry checks.
             */
            LOGGER.error(
                    "Failed while checking game expiry.",
                    e
            );
        }
    }

    // ==========================================================
    // CHANNEL NOTIFICATION
    // ==========================================================

    private static void notifyChannel(
            JDA jda,
            GameSession game,
            long timeoutHours
    ) {

        MessageChannel channel;

        try {

            channel =
                    jda.getChannelById(
                            MessageChannel.class,
                            game.getChannelId()
                    );

        } catch (Exception e) {

            LOGGER.warn(
                    "Could not find channel {} for expired Game {}.",
                    game.getChannelId(),
                    game.getShortGameId(),
                    e
            );

            return;
        }

        if (channel == null) {

            LOGGER.warn(
                    "Channel {} is not available for expired Game {}.",
                    game.getChannelId(),
                    game.getShortGameId()
            );

            return;
        }

        String timeoutText =
                formatTimeout(
                        timeoutHours
                );

        channel.sendMessage(
                        "⌛ **Game "
                                + game.getShortGameId()
                                + " abandoned due to inactivity**\n\n"
                                + "<@"
                                + game.getWhitePlayerId()
                                + "> vs <@"
                                + game.getBlackPlayerId()
                                + ">\n\n"
                                + "There was no game activity for **"
                                + timeoutText
                                + "**, so the game has been closed.\n"
                                + "No winner or loser was recorded."
                )
                .queue(
                        ignored -> {
                        },
                        error ->
                                LOGGER.warn(
                                        "Failed to send expiry notification for Game {}.",
                                        game.getShortGameId(),
                                        error
                                )
                );
    }

    // ==========================================================
    // TIMEOUT CONFIG
    // ==========================================================

    private static long getTimeoutHours() {

        String configured =
                System.getenv(
                        "BLIND_CHESS_GAME_TIMEOUT_HOURS"
                );

        if (configured == null
                || configured.isBlank()) {

            return DEFAULT_TIMEOUT_HOURS;
        }

        try {

            long hours =
                    Long.parseLong(
                            configured.trim()
                    );

            if (hours <= 0) {

                LOGGER.warn(
                        "BLIND_CHESS_GAME_TIMEOUT_HOURS must be greater than 0. Using {} hours.",
                        DEFAULT_TIMEOUT_HOURS
                );

                return DEFAULT_TIMEOUT_HOURS;
            }

            return hours;

        } catch (NumberFormatException e) {

            LOGGER.warn(
                    "Invalid BLIND_CHESS_GAME_TIMEOUT_HOURS. Using {} hours.",
                    DEFAULT_TIMEOUT_HOURS
            );

            return DEFAULT_TIMEOUT_HOURS;
        }
    }

    // ==========================================================
    // FORMAT TIME
    // ==========================================================

    private static String formatTimeout(
            long hours
    ) {

        if (hours % 24 == 0) {

            long days =
                    hours / 24;

            return days
                    + (days == 1
                    ? " day"
                    : " days");
        }

        return hours
                + (hours == 1
                ? " hour"
                : " hours");
    }
}
