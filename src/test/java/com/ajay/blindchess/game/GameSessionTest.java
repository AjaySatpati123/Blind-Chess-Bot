package com.ajay.blindchess.game;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GameSessionTest {

    private static final String WHITE =
            "white";

    private static final String BLACK =
            "black";

    private GameSession newGame() {

        return new GameSession(
                "channel",
                WHITE,
                BLACK
        );
    }

    @Test
    void resignationShouldFinishGame() {

        GameSession game =
                newGame();

        game.finishGame(
                0,
                1,
                "Resignation"
        );

        assertFalse(
                game.isActive()
        );

        assertEquals(
                0,
                game.getWhiteScore()
        );

        assertEquals(
                1,
                game.getBlackScore()
        );

        assertEquals(
                "Resignation",
                game.getEndReason()
        );
    }

    @Test
    void drawAgreementShouldGiveHalfPointEach() {

        GameSession game =
                newGame();

        game.finishGame(
                0.5,
                0.5,
                "Draw Agreement"
        );

        assertFalse(
                game.isActive()
        );

        assertEquals(
                0.5,
                game.getWhiteScore()
        );

        assertEquals(
                0.5,
                game.getBlackScore()
        );

        assertEquals(
                "Draw Agreement",
                game.getEndReason()
        );
    }

    @Test
    void cancellationShouldEndGame() {

        GameSession game =
                newGame();

        game.endGame();

        assertFalse(
                game.isActive()
        );
    }

    @Test
    void abandonmentShouldEndGameWithReason() {

        GameSession game =
                newGame();

        game.abandonGame(
                "Abandoned due to inactivity"
        );

        assertFalse(
                game.isActive()
        );

        assertEquals(
                "Abandoned due to inactivity",
                game.getEndReason()
        );
    }

    @Test
    void shouldTrackBoardReveals() {

        GameSession game =
                newGame();

        game.recordShowBoard(
                WHITE
        );

        game.recordShowBoard(
                WHITE
        );

        game.recordShowBoard(
                BLACK
        );

        assertEquals(
                2,
                game.getWhiteShowBoardCount()
        );

        assertEquals(
                1,
                game.getBlackShowBoardCount()
        );

        assertEquals(
                2,
                game.getWhiteShowBoardHistory()
                        .size()
        );

        assertEquals(
                1,
                game.getBlackShowBoardHistory()
                        .size()
        );
    }
}