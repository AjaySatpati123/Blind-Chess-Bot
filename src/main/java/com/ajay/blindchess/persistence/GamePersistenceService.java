package com.ajay.blindchess.persistence;

import com.ajay.blindchess.game.GameSession;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import com.github.bhlangonijr.chesslib.Board;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;

import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import java.util.ArrayList;
import java.util.List;

public class GamePersistenceService {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(GamePersistenceService.class);

    private static final Path DATA_DIR =
            Path.of("data");

    private static final Path GAME_FILE =
            DATA_DIR.resolve(
                    "games.json"
            );

    private static final Path TEMP_FILE =
            DATA_DIR.resolve(
                    "games.tmp.json"
            );

    private static final Path BACKUP_FILE =
            DATA_DIR.resolve(
                    "games.json.bak"
            );

    private final ObjectMapper objectMapper =
            new ObjectMapper()
                    .enable(
                            SerializationFeature.INDENT_OUTPUT
                    );

    // ==========================================================
    // SAVE
    // ==========================================================

    public synchronized void save(
            List<GameSession> games
    ) {

        try {

            Files.createDirectories(
                    DATA_DIR
            );

            // ==================================================
            // CONVERT LIVE GAMES TO SNAPSHOTS
            // ==================================================

            List<GameSnapshot> snapshots =
                    new ArrayList<>();

            for (GameSession game :
                    games) {

                snapshots.add(
                        createSnapshot(
                                game
                        )
                );
            }

            // ==================================================
            // WRITE TEMP FILE FIRST
            // ==================================================

            objectMapper.writeValue(
                    TEMP_FILE.toFile(),
                    snapshots
            );

            // ==================================================
            // VALIDATE TEMP FILE
            // ==================================================

            /*
             * We immediately read the file back.
             *
             * If serialization somehow produced an unreadable
             * file, we do NOT touch games.json.
             */
            List<GameSnapshot> validation =
                    readSnapshots(
                            TEMP_FILE
                    );

            if (validation.size()
                    != snapshots.size()) {

                throw new IOException(
                        "Temporary persistence validation failed. "
                                + "Expected "
                                + snapshots.size()
                                + " games but read "
                                + validation.size()
                                + "."
                );
            }

            // ==================================================
            // BACKUP CURRENT GOOD PRIMARY FILE
            // ==================================================

            if (Files.exists(
                    GAME_FILE
            )) {

                if (isValidGameFile(
                        GAME_FILE
                )) {

                    /*
                     * COPY rather than MOVE.
                     *
                     * If replacing games.json fails afterward,
                     * the current primary file still exists.
                     */
                    Files.copy(
                            GAME_FILE,
                            BACKUP_FILE,
                            StandardCopyOption.REPLACE_EXISTING
                    );

                } else {

                    /*
                     * Very important:
                     *
                     * Do NOT overwrite a potentially good backup
                     * with a corrupt primary file.
                     */
                    LOGGER.warn(
                            "Current games.json is invalid. Preserving the existing backup."
                    );
                }
            }

            // ==================================================
            // REPLACE PRIMARY
            // ==================================================

            replaceFile(
                    TEMP_FILE,
                    GAME_FILE
            );

        } catch (Exception e) {

            LOGGER.error(
                    "Failed to persist game state.",
                    e
            );

            /*
             * Saving failure should be visible to callers.
             *
             * Otherwise the bot could continue assuming its
             * state was persisted when it actually wasn't.
             */
            throw new IllegalStateException(
                    "Could not persist game state.",
                    e
            );
        }
    }

    // ==========================================================
    // LOAD
    // ==========================================================

    public synchronized List<GameSession> load() {

        // ======================================================
        // FIRST RUN
        // ======================================================

        if (!Files.exists(
                GAME_FILE
        )
                && !Files.exists(
                BACKUP_FILE
        )) {

            LOGGER.debug(
                    "No saved games found."
            );

            return new ArrayList<>();
        }

        // ======================================================
        // TRY PRIMARY
        // ======================================================

        Exception primaryFailure = null;

        if (Files.exists(
                GAME_FILE
        )) {

            try {

                List<GameSession> games =
                        loadFromFile(
                                GAME_FILE
                        );

                LOGGER.debug(
                        "Loaded {} games from games.json.",
                        games.size()
                );

                return games;

            } catch (Exception primaryError) {

                primaryFailure = primaryError;
                LOGGER.warn(
                        "Primary game persistence file is invalid. Attempting backup recovery."
                );
            }
        }

        // ======================================================
        // TRY BACKUP
        // ======================================================

        if (Files.exists(
                BACKUP_FILE
        )) {

            try {

                List<GameSession> games =
                        loadFromFile(
                                BACKUP_FILE
                        );

                // ==============================================
                // RESTORE BACKUP AS PRIMARY
                // ==============================================

                restorePrimaryFromBackup();

                LOGGER.info(
                        "Recovered {} games from backup and restored games.json.",
                        games.size()
                );

                return games;

            } catch (Exception backupError) {

                LOGGER.error(
                        "Failed to recover game persistence from games.json.bak.",
                        backupError
                );
            }
        } else if (primaryFailure != null) {
            LOGGER.error(
                    "Failed to load games.json and no backup is available.",
                    primaryFailure
            );
        }

        // ======================================================
        // DO NOT RETURN EMPTY
        // ======================================================

        /*
         * This is the key safety behavior.
         *
         * Returning an empty list here could later cause
         * GameManager.saveNow() to overwrite recoverable data
         * with [].
         */
        throw new IllegalStateException(
                "Unable to load game persistence. "
                        + "Both games.json and games.json.bak "
                        + "are missing, corrupt, or invalid."
        );
    }

    // ==========================================================
    // LOAD ONE FILE
    // ==========================================================

    private List<GameSession> loadFromFile(
            Path file
    ) throws IOException {

        List<GameSnapshot> snapshots =
                readSnapshots(
                        file
                );

        List<GameSession> games =
                new ArrayList<>();

        for (GameSnapshot snapshot :
                snapshots) {

            GameSession game =
                    restoreGame(
                            snapshot
                    );

            games.add(
                    game
            );

            LOGGER.debug(
                    "Restored Game {} from {}.",
                    game.getShortGameId(),
                    file
            );
        }

        return games;
    }

    // ==========================================================
    // READ SNAPSHOT FILE
    // ==========================================================

    private List<GameSnapshot> readSnapshots(
            Path file
    ) throws IOException {

        List<GameSnapshot> snapshots =
                objectMapper.readValue(
                        file.toFile(),
                        new TypeReference<
                                List<GameSnapshot>
                                >() {
                        }
                );

        if (snapshots == null) {

            throw new IOException(
                    "Persistence file returned null."
            );
        }

        return snapshots;
    }

    // ==========================================================
    // VALIDATE EXISTING PRIMARY
    // ==========================================================

    private boolean isValidGameFile(
            Path file
    ) {

        try {

            /*
             * Don't just check whether JSON parses.
             *
             * Also rebuild every game so malformed FEN or
             * move history cannot be considered a good backup.
             */
            loadFromFile(
                    file
            );

            return true;

        } catch (Exception e) {

            LOGGER.debug(
                    "Game persistence file {} failed validation.",
                    file,
                    e
            );

            return false;
        }
    }

    // ==========================================================
    // RESTORE BACKUP INTO PRIMARY
    // ==========================================================

    private void restorePrimaryFromBackup()
            throws IOException {

        /*
         * Copy backup into the temp file first so that the
         * normal atomic replacement strategy is still used.
         */
        Files.copy(
                BACKUP_FILE,
                TEMP_FILE,
                StandardCopyOption.REPLACE_EXISTING
        );

        // Validate before replacing primary
        loadFromFile(
                TEMP_FILE
        );

        replaceFile(
                TEMP_FILE,
                GAME_FILE
        );
    }

    // ==========================================================
    // ATOMIC FILE REPLACEMENT
    // ==========================================================

    private void replaceFile(
            Path source,
            Path destination
    ) throws IOException {

        try {

            Files.move(
                    source,
                    destination,
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
            );

        } catch (
                AtomicMoveNotSupportedException e
        ) {

            /*
             * Some filesystems do not support ATOMIC_MOVE.
             */
            LOGGER.warn(
                    "Atomic replacement is unavailable for {}. Falling back to a regular move.",
                    destination
            );

            Files.move(
                    source,
                    destination,
                    StandardCopyOption.REPLACE_EXISTING
            );
        }
    }

    // ==========================================================
    // GAME -> SNAPSHOT
    // ==========================================================

    private GameSnapshot createSnapshot(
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
    // SNAPSHOT -> GAME
    // ==========================================================

    private GameSession restoreGame(
            GameSnapshot snapshot
    ) throws IOException {

        // ======================================================
        // REBUILD BOARD BY REPLAYING MOVES
        // ======================================================

        Board board =
                new Board();

        try {

            for (String san :
                    snapshot.moveHistory()) {

                boolean success =
                        board.doMove(
                                san
                        );

                if (!success) {

                    throw new IllegalStateException(
                            "Could not replay SAN move: "
                                    + san
                    );
                }
            }

        } catch (Exception e) {

            throw new IOException(
                    "Failed to replay moves for Game "
                            + snapshot.gameId(),
                    e
            );
        }

        // ======================================================
        // VERIFY SAVED FEN
        // ======================================================

        String reconstructedFen =
                board.getFen();

        if (!reconstructedFen.equals(
                snapshot.fen()
        )) {

            throw new IOException(
                    "FEN mismatch for Game "
                            + snapshot.gameId()
                            + ". Saved: "
                            + snapshot.fen()
                            + " | Reconstructed: "
                            + reconstructedFen
            );
        }

        // ======================================================
        // RECREATE SESSION
        // ======================================================

        return new GameSession(

                snapshot.gameId(),

                snapshot.channelId(),

                snapshot.whitePlayerId(),

                snapshot.blackPlayerId(),

                board,

                new ArrayList<>(
                        snapshot.moveHistory()
                ),

                snapshot.whiteShowBoardCount(),

                snapshot.blackShowBoardCount(),

                new ArrayList<>(
                        snapshot.whiteShowBoardHistory()
                ),

                new ArrayList<>(
                        snapshot.blackShowBoardHistory()
                ),

                snapshot.active(),

                snapshot.whiteScore(),

                snapshot.blackScore(),

                snapshot.endReason(),

                snapshot.createdAtMillis(),

                snapshot.lastActivityMillis()
        );
    }
}
