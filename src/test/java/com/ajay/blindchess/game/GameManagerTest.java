package com.ajay.blindchess.game;

import com.ajay.blindchess.persistence.GamePersistenceService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class GameManagerTest {

    private final List<String> createdGameIds =
            new ArrayList<>();

    @Test
    void shouldSaveOnlyOneGameForConcurrentSelectionsOfTheSameChallenge() throws Exception {
        String messageId = UUID.randomUUID().toString();
        GameSession first = GameSession.fromChallenge(messageId, "channel", "white", "black");
        GameSession second = GameSession.fromChallenge(messageId, "channel", "black", "white");
        createdGameIds.add(first.getGameId());

        GameManager manager = GameManager.getInstance();
        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            var firstAdd = workers.submit(() -> manager.addGame(first));
            var secondAdd = workers.submit(() -> manager.addGame(second));
            boolean firstWon = firstAdd.get(5, TimeUnit.SECONDS);
            assertNotEquals(firstWon, secondAdd.get(5, TimeUnit.SECONDS));
            assertSame(firstWon ? first : second, manager.getGame(first.getGameId()));
        }

        List<GameSession> saved = new GamePersistenceService().load().stream()
                .filter(game -> game.getGameId().equals(first.getGameId()))
                .toList();
        assertEquals(1, saved.size());
        assertEquals(manager.getGame(first.getGameId()).getWhitePlayerId(), saved.getFirst().getWhitePlayerId());
    }

    @AfterEach
    void cleanUp() {

        for (String gameId :
                createdGameIds) {

            GameManager.getInstance()
                    .removeGame(
                            gameId
                    );
        }
    }

    @Test
    void shouldReturnAllPlayerGamesInSameChannel() {

        String playerId =
                "player-"
                        + UUID.randomUUID();

        String channelId =
                "channel-"
                        + UUID.randomUUID();

        GameSession game1 =
                new GameSession(
                        channelId,
                        playerId,
                        "opponent-1"
                );

        GameSession game2 =
                new GameSession(
                        channelId,
                        "opponent-2",
                        playerId
                );

        GameManager.getInstance()
                .addGame(
                        game1
                );

        GameManager.getInstance()
                .addGame(
                        game2
                );

        createdGameIds.add(
                game1.getGameId()
        );

        createdGameIds.add(
                game2.getGameId()
        );

        List<GameSession> games =
                GameManager.getInstance()
                        .getActiveGamesForPlayerInChannel(
                                playerId,
                                channelId
                        );

        assertEquals(
                2,
                games.size()
        );

        assertTrue(
                games.contains(
                        game1
                )
        );

        assertTrue(
                games.contains(
                        game2
                )
        );
    }

    @Test
    void shouldNotReturnGamesFromOtherChannel() {

        String playerId =
                "player-"
                        + UUID.randomUUID();

        GameSession game =
                new GameSession(
                        "channel-A",
                        playerId,
                        "opponent"
                );

        GameManager.getInstance()
                .addGame(
                        game
                );

        createdGameIds.add(
                game.getGameId()
        );

        List<GameSession> games =
                GameManager.getInstance()
                        .getActiveGamesForPlayerInChannel(
                                playerId,
                                "channel-B"
                        );

        assertTrue(
                games.isEmpty()
        );
    }

    @Test
    void finishedGameShouldNotBeReturned() {

        String playerId =
                "player-"
                        + UUID.randomUUID();

        String channelId =
                "channel-"
                        + UUID.randomUUID();

        GameSession game =
                new GameSession(
                        channelId,
                        playerId,
                        "opponent"
                );

        game.finishGame(
                1,
                0,
                "Checkmate"
        );

        GameManager.getInstance()
                .addGame(
                        game
                );

        createdGameIds.add(
                game.getGameId()
        );

        List<GameSession> games =
                GameManager.getInstance()
                        .getActiveGamesForPlayerInChannel(
                                playerId,
                                channelId
                        );

        assertTrue(
                games.isEmpty()
        );
    }
}
