package com.ajay.blindchess.persistence;

import com.ajay.blindchess.game.GameSession;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class GamePersistenceServiceTest {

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

    // ==========================================================
    // SETUP / CLEANUP
    // ==========================================================

    @BeforeEach
    void cleanBefore()
            throws Exception {

        deleteTestFiles();
    }

    @AfterEach
    void cleanAfter()
            throws Exception {

        deleteTestFiles();
    }

    // ==========================================================
    // BASIC SAVE + RESTORE
    // ==========================================================

    @Test
    void shouldSaveAndRestoreGame()
            throws Exception {

        GameSession original =
                new GameSession(
                        "channel-123",
                        "white-123",
                        "black-123"
                );

        // ==============================================
        // e4
        // ==============================================

        assertTrue(
                original.getBoard()
                        .doMove(
                                "e4"
                        )
        );

        original.addMove(
                "e4"
        );

        // ==============================================
        // e5
        // ==============================================

        assertTrue(
                original.getBoard()
                        .doMove(
                                "e5"
                        )
        );

        original.addMove(
                "e5"
        );

        // ==============================================
        // Nf3
        // ==============================================

        assertTrue(
                original.getBoard()
                        .doMove(
                                "Nf3"
                        )
        );

        original.addMove(
                "Nf3"
        );

        // ==============================================
        // SHOWBOARD HISTORY
        // ==============================================

        original.recordShowBoard(
                "white-123"
        );

        String expectedFen =
                original.getBoard()
                        .getFen();

        GamePersistenceService persistence =
                new GamePersistenceService();

        persistence.save(
                List.of(
                        original
                )
        );

        // ==============================================
        // FILE CREATED
        // ==============================================

        assertTrue(
                Files.exists(
                        GAME_FILE
                )
        );

        // ==============================================
        // LOAD
        // ==============================================

        List<GameSession> restored =
                persistence.load();

        assertEquals(
                1,
                restored.size()
        );

        GameSession loaded =
                restored.getFirst();

        // ==============================================
        // BASIC FIELDS
        // ==============================================

        assertEquals(
                original.getGameId(),
                loaded.getGameId()
        );

        assertEquals(
                "channel-123",
                loaded.getChannelId()
        );

        assertEquals(
                "white-123",
                loaded.getWhitePlayerId()
        );

        assertEquals(
                "black-123",
                loaded.getBlackPlayerId()
        );

        // ==============================================
        // MOVE HISTORY
        // ==============================================

        assertEquals(
                List.of(
                        "e4",
                        "e5",
                        "Nf3"
                ),
                loaded.getMoveHistory()
        );

        // ==============================================
        // BOARD STATE
        // ==============================================

        assertEquals(
                expectedFen,
                loaded.getBoard()
                        .getFen()
        );

        // ==============================================
        // SHOWBOARD DATA
        // ==============================================

        assertEquals(
                1,
                loaded.getWhiteShowBoardCount()
        );

        assertEquals(
                0,
                loaded.getBlackShowBoardCount()
        );

        // ==============================================
        // GAME STILL ACTIVE
        // ==============================================

        assertTrue(
                loaded.isActive()
        );
    }

    // ==========================================================
    // BACKUP CREATION
    // ==========================================================

    @Test
    void shouldCreateBackupWhenSavingExistingPrimary()
            throws Exception {

        GameSession game =
                new GameSession(
                        "channel-backup",
                        "white-backup",
                        "black-backup"
                );

        GamePersistenceService persistence =
                new GamePersistenceService();

        // First save creates games.json
        persistence.save(
                List.of(
                        game
                )
        );

        assertTrue(
                Files.exists(
                        GAME_FILE
                )
        );

        assertFalse(
                Files.exists(
                        BACKUP_FILE
                )
        );

        // Second save should backup existing games.json
        persistence.save(
                List.of(
                        game
                )
        );

        assertTrue(
                Files.exists(
                        GAME_FILE
                )
        );

        assertTrue(
                Files.exists(
                        BACKUP_FILE
                )
        );
    }

    // ==========================================================
    // BACKUP RECOVERY
    // ==========================================================

    @Test
    void shouldRecoverFromBackupWhenPrimaryIsCorrupt()
            throws Exception {

        GameSession game =
                new GameSession(
                        "channel-backup",
                        "white-backup",
                        "black-backup"
                );

        GamePersistenceService persistence =
                new GamePersistenceService();

        // ==============================================
        // FIRST SAVE
        // ==============================================

        persistence.save(
                List.of(
                        game
                )
        );

        // ==============================================
        // SECOND SAVE
        //
        // This creates games.json.bak
        // ==============================================

        persistence.save(
                List.of(
                        game
                )
        );

        assertTrue(
                Files.exists(
                        BACKUP_FILE
                )
        );

        // ==============================================
        // CORRUPT PRIMARY
        // ==============================================

        Files.writeString(
                GAME_FILE,
                "{ THIS IS BROKEN JSON"
        );

        // ==============================================
        // LOAD
        //
        // Should fall back to backup
        // ==============================================

        List<GameSession> restored =
                persistence.load();

        assertEquals(
                1,
                restored.size()
        );

        assertEquals(
                game.getGameId(),
                restored.getFirst()
                        .getGameId()
        );

        // ==============================================
        // PRIMARY SHOULD BE REPAIRED
        // ==============================================

        assertDoesNotThrow(
                persistence::load
        );

        assertTrue(
                Files.exists(
                        GAME_FILE
                )
        );
    }

    // ==========================================================
    // BOTH FILES CORRUPT
    // ==========================================================

    @Test
    void shouldFailInsteadOfReturningEmptyWhenPrimaryAndBackupAreCorrupt()
            throws Exception {

        Files.createDirectories(
                DATA_DIR
        );

        Files.writeString(
                GAME_FILE,
                "{ broken primary"
        );

        Files.writeString(
                BACKUP_FILE,
                "{ broken backup"
        );

        GamePersistenceService persistence =
                new GamePersistenceService();

        assertThrows(
                IllegalStateException.class,
                persistence::load
        );
    }

    // ==========================================================
    // FIRST RUN
    // ==========================================================

    @Test
    void shouldReturnEmptyListWhenNoPersistenceFilesExist() {

        GamePersistenceService persistence =
                new GamePersistenceService();

        List<GameSession> games =
                persistence.load();

        assertNotNull(
                games
        );

        assertTrue(
                games.isEmpty()
        );
    }

    // ==========================================================
    // CORRUPT PRIMARY MUST NOT DESTROY GOOD BACKUP
    // ==========================================================

    @Test
    void shouldPreserveGoodBackupWhenPrimaryIsCorruptDuringSave()
            throws Exception {

        GameSession game =
                new GameSession(
                        "channel-preserve",
                        "white-preserve",
                        "black-preserve"
                );

        GamePersistenceService persistence =
                new GamePersistenceService();

        // ==============================================
        // SAVE TWICE TO CREATE BACKUP
        // ==============================================

        persistence.save(
                List.of(
                        game
                )
        );

        persistence.save(
                List.of(
                        game
                )
        );

        assertTrue(
                Files.exists(
                        BACKUP_FILE
                )
        );

        String backupBefore =
                Files.readString(
                        BACKUP_FILE
                );

        // ==============================================
        // CORRUPT PRIMARY
        // ==============================================

        Files.writeString(
                GAME_FILE,
                "{ corrupt primary"
        );

        // ==============================================
        // SAVE AGAIN
        //
        // The corrupt primary must NOT replace
        // the existing good backup.
        // ==============================================

        persistence.save(
                List.of(
                        game
                )
        );

        String backupAfter =
                Files.readString(
                        BACKUP_FILE
                );

        assertEquals(
                backupBefore,
                backupAfter
        );
    }

    // ==========================================================
    // FINISHED GAME STATE
    // ==========================================================

    @Test
    void shouldRestoreFinishedGameState()
            throws Exception {

        GameSession original =
                new GameSession(
                        "finished-channel",
                        "finished-white",
                        "finished-black"
                );

        original.finishGame(
                1,
                0,
                "Checkmate"
        );

        GamePersistenceService persistence =
                new GamePersistenceService();

        persistence.save(
                List.of(
                        original
                )
        );

        List<GameSession> restored =
                persistence.load();

        assertEquals(
                1,
                restored.size()
        );

        GameSession loaded =
                restored.getFirst();

        assertFalse(
                loaded.isActive()
        );

        assertEquals(
                1,
                loaded.getWhiteScore()
        );

        assertEquals(
                0,
                loaded.getBlackScore()
        );

        assertEquals(
                "Checkmate",
                loaded.getEndReason()
        );
    }

    // ==========================================================
    // MULTIPLE GAMES
    // ==========================================================

    @Test
    void shouldRestoreMultipleGames()
            throws Exception {

        GameSession game1 =
                new GameSession(
                        "channel-1",
                        "white-1",
                        "black-1"
                );

        GameSession game2 =
                new GameSession(
                        "channel-2",
                        "white-2",
                        "black-2"
                );

        GamePersistenceService persistence =
                new GamePersistenceService();

        persistence.save(
                List.of(
                        game1,
                        game2
                )
        );

        List<GameSession> restored =
                persistence.load();

        assertEquals(
                2,
                restored.size()
        );

        assertTrue(
                restored.stream()
                        .anyMatch(
                                game ->
                                        game.getGameId()
                                                .equals(
                                                        game1.getGameId()
                                                )
                        )
        );

        assertTrue(
                restored.stream()
                        .anyMatch(
                                game ->
                                        game.getGameId()
                                                .equals(
                                                        game2.getGameId()
                                                )
                        )
        );
    }

    // ==========================================================
    // CLEANUP
    // ==========================================================

    private void deleteTestFiles()
            throws Exception {

        Files.deleteIfExists(
                GAME_FILE
        );

        Files.deleteIfExists(
                TEMP_FILE
        );

        Files.deleteIfExists(
                BACKUP_FILE
        );
    }
}