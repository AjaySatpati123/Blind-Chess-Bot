package com.ajay.blindchess.game;

import com.github.bhlangonijr.chesslib.Piece;
import com.github.bhlangonijr.chesslib.Square;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GameSessionTest {

    @Test
    void shouldRecordThePositionThatWasCapturedBeforeAnotherMove() {
        GameSession game = newGame();
        GameSession.BoardReveal reveal = game.captureBoardReveal();

        synchronized (game) {
            assertTrue(game.getBoard().doMove("e4"));
            game.addMove("e4");
        }

        assertEquals(Piece.WHITE_PAWN, reveal.board().getPiece(Square.E2));
        assertEquals(Piece.NONE, reveal.board().getPiece(Square.E4));
        assertEquals(0, game.getWhiteShowBoardCount(), "Capturing alone must not count as delivery");
        assertEquals(1, game.recordShowBoard(WHITE, reveal.ply()));
        assertTrue(game.getFormattedShowBoardHistory(WHITE).contains("Before the first move"));
    }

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
