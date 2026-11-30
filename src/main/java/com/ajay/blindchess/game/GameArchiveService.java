package com.ajay.blindchess.game;

import com.ajay.blindchess.persistence.GameSnapshot;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;

import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import java.time.Duration;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class GameArchiveService {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(
                    GameArchiveService.class
            );

    private static final long DEFAULT_RETENTION_DAYS =
            30;

    private static final Path DATA_DIR =
            Path.of("data");

    private static final Path ARCHIVE_FILE =
            DATA_DIR.resolve(
                    "games-archive.json"
            );

    private static final Path TEMP_FILE =
            DATA_DIR.resolve(
                    "games-archive.tmp.json"
            );

    private static final ObjectMapper OBJECT_MAPPER =
            new ObjectMapper()
                    .enable(
                            SerializationFeature.INDENT_OUTPUT
                    );

    private GameArchiveService() {
    }

    // ==========================================================
    // NORMAL PRODUCTION CLEANUP
    // ==========================================================

    public static int cleanupOldCompletedGames() {

        long retentionDays =
                getRetentionDays();

        return cleanupOldCompletedGames(
                Duration.ofDays(
                        retentionDays
                )
        );
    }

    // ==========================================================
    // PACKAGE-PRIVATE VERSION FOR TESTS
    // ==========================================================

    static int cleanupOldCompletedGames(
            Duration retention
    ) {

        long now =
                System.currentTimeMillis();

        long cutoff =
                now - retention.toMillis();

        List<GameSession> candidates =
                new ArrayList<>();

        for (GameSession game :
                GameManager.getInstance()
                        .getAllGames()) {

            synchronized (game) {

                // Never archive an active game
                if (game.isActive()) {
                    continue;
                }

                // Finished game is still within retention period
                if (game.getLastActivityMillis()
                        > cutoff) {

                    continue;
                }

                candidates.add(
                        game
                );
            }
        }

        if (candidates.isEmpty()) {
            return 0;
        }

        // ======================================================
        // ARCHIVE FIRST
        // ======================================================

        /*
         * Important:
         *
         * Never remove games from the live manager until
         * archive writing succeeds.
         */
        try {

            archiveGames(
                    candidates
            );

        } catch (Exception e) {

            LOGGER.error(
                    "Failed to archive {} completed games. Live games were not removed.",
                    candidates.size(),
                    e
            );

            return 0;
        }

        // ======================================================
        // REMOVE FROM LIVE GAME MANAGER
        // ======================================================

        List<String> gameIds =
                candidates.stream()
                        .map(
                                GameSession::getGameId
                        )
                        .toList();

        GameManager.getInstance()
                .removeGames(
                        gameIds
                );

        LOGGER.info(
                "Archived {} completed games.",
                candidates.size()
        );

        return candidates.size();
    }

    // ==========================================================
    // ARCHIVE GAMES
    // ==========================================================

    private static void archiveGames(
            List<GameSession> games
    ) throws IOException {

        Files.createDirectories(
                DATA_DIR
        );

        // ======================================================
        // LOAD EXISTING ARCHIVE
        // ======================================================

        List<GameSnapshot> existing =
                loadArchive();

        /*
         * Key by gameId.
         *
         * This prevents duplicates if cleanup runs twice
         * after a previous persistence problem.
         */
        Map<String, GameSnapshot> merged =
                new LinkedHashMap<>();

        for (GameSnapshot snapshot :
                existing) {

            merged.put(
                    snapshot.gameId(),
                    snapshot
            );
        }

        // ======================================================
        // ADD NEW GAMES
        // ======================================================

        for (GameSession game :
                games) {

            GameSnapshot snapshot =
                    createSnapshot(
                            game
                    );

            merged.put(
                    snapshot.gameId(),
                    snapshot
            );
        }

        // ======================================================
        // WRITE TEMP FILE
        // ======================================================

        OBJECT_MAPPER.writeValue(
                TEMP_FILE.toFile(),
                new ArrayList<>(
                        merged.values()
                )
        );

        // ======================================================
        // ATOMIC REPLACE WHEN SUPPORTED
        // ======================================================

        try {

            Files.move(
                    TEMP_FILE,
                    ARCHIVE_FILE,
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
            );

        } catch (
                AtomicMoveNotSupportedException e
        ) {

            Files.move(
                    TEMP_FILE,
                    ARCHIVE_FILE,
                    StandardCopyOption.REPLACE_EXISTING
            );
        }
    }

    // ==========================================================
    // LOAD ARCHIVE
    // ==========================================================

    private static List<GameSnapshot> loadArchive()
            throws IOException {

        if (!Files.exists(
                ARCHIVE_FILE
        )) {

            return new ArrayList<>();
        }

        return OBJECT_MAPPER.readValue(
                ARCHIVE_FILE.toFile(),
                new TypeReference<
                        List<GameSnapshot>
                        >() {
                }
        );
    }

    // ==========================================================
    // CREATE SNAPSHOT
    // ==========================================================

    private static GameSnapshot createSnapshot(
            GameSession game
    ) {

        synchronized (game) {

            return new GameSnapshot(

                    game.getGameId(),

                    game.getChannelId(),

                    game.getWhitePlayerId(),

                    game.getBlackPlayerId(),

                    game.getBoard()
                            .getFen(),

                    new ArrayList<>(
                            game.getMoveHistory()
                    ),

                    game.getWhiteShowBoardCount(),

                    game.getBlackShowBoardCount(),

                    new ArrayList<>(
                            game.getWhiteShowBoardHistory()
                    ),

                    new ArrayList<>(
                            game.getBlackShowBoardHistory()
                    ),

                    game.isActive(),

                    game.getWhiteScore(),

                    game.getBlackScore(),

                    game.getEndReason(),

                    game.getCreatedAtMillis(),

                    game.getLastActivityMillis()
            );
        }
    }

    // ==========================================================
    // RETENTION CONFIG
    // ==========================================================

    private static long getRetentionDays() {

        String value =
                System.getenv(
                        "BLIND_CHESS_COMPLETED_RETENTION_DAYS"
                );

        if (value == null
                || value.isBlank()) {

            return DEFAULT_RETENTION_DAYS;
        }

        try {

            long days =
                    Long.parseLong(
                            value.trim()
                    );

            if (days < 0) {

                LOGGER.warn(
                        "BLIND_CHESS_COMPLETED_RETENTION_DAYS cannot be negative. Using {} days.",
                        DEFAULT_RETENTION_DAYS
                );

                return DEFAULT_RETENTION_DAYS;
            }

            return days;

        } catch (
                NumberFormatException e
        ) {

            LOGGER.warn(
                    "Invalid BLIND_CHESS_COMPLETED_RETENTION_DAYS. Using {} days.",
                    DEFAULT_RETENTION_DAYS
            );

            return DEFAULT_RETENTION_DAYS;
        }
    }
}