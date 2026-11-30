package com.ajay.blindchess.game;

import com.ajay.blindchess.persistence.GameSnapshot;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import java.time.Duration;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class GameArchiveServiceTest {

    private static final Path ARCHIVE_FILE =
            Path.of(
                    "data",
                    "games-archive.json"
            );

    private static final Path TEMP_FILE =
            Path.of(
                    "data",
                    "games-archive.tmp.json"
            );

    private final ObjectMapper mapper =
            new ObjectMapper();

    private GameSession activeGame;
    private GameSession completedGame;

    @BeforeEach
    void setUp()
            throws Exception {

        Files.deleteIfExists(
                ARCHIVE_FILE
        );

        Files.deleteIfExists(
                TEMP_FILE
        );

        String suffix =
                UUID.randomUUID()
                        .toString();

        activeGame =
                new GameSession(
                        "active-channel-" + suffix,
                        "white-active-" + suffix,
                        "black-active-" + suffix
                );

        completedGame =
                new GameSession(
                        "completed-channel-" + suffix,
                        "white-completed-" + suffix,
                        "black-completed-" + suffix
                );

        completedGame.finishGame(
                1,
                0,
                "Checkmate"
        );

        GameManager.getInstance()
                .addGame(
                        activeGame
                );

        GameManager.getInstance()
                .addGame(
                        completedGame
                );
    }

    @AfterEach
    void cleanUp()
            throws Exception {

        GameManager.getInstance()
                .removeGame(
                        activeGame.getGameId()
                );

        GameManager.getInstance()
                .removeGame(
                        completedGame.getGameId()
                );

        Files.deleteIfExists(
                ARCHIVE_FILE
        );

        Files.deleteIfExists(
                TEMP_FILE
        );
    }

    @Test
    void shouldArchiveCompletedGameButKeepActiveGame()
            throws Exception {

        int archived =
                GameArchiveService
                        .cleanupOldCompletedGames(
                                Duration.ZERO
                        );

        assertEquals(
                1,
                archived
        );

        // Active game remains live
        assertNotNull(
                GameManager.getInstance()
                        .getGame(
                                activeGame.getGameId()
                        )
        );

        // Completed game removed from live manager
        assertNull(
                GameManager.getInstance()
                        .getGame(
                                completedGame.getGameId()
                        )
        );

        assertTrue(
                Files.exists(
                        ARCHIVE_FILE
                )
        );

        List<GameSnapshot> snapshots =
                mapper.readValue(
                        ARCHIVE_FILE.toFile(),
                        new TypeReference<
                                List<GameSnapshot>
                                >() {
                        }
                );

        assertTrue(
                snapshots.stream()
                        .anyMatch(
                                snapshot ->
                                        snapshot.gameId()
                                                .equals(
                                                        completedGame
                                                                .getGameId()
                                                )
                        )
        );

        assertFalse(
                snapshots.stream()
                        .anyMatch(
                                snapshot ->
                                        snapshot.gameId()
                                                .equals(
                                                        activeGame
                                                                .getGameId()
                                                )
                        )
        );
    }
}