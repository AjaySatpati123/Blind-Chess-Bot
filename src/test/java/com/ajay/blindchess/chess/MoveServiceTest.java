package com.ajay.blindchess.chess;

import com.ajay.blindchess.game.GameManager;
import com.ajay.blindchess.game.GameSession;

import com.github.bhlangonijr.chesslib.Piece;
import com.github.bhlangonijr.chesslib.Side;
import com.github.bhlangonijr.chesslib.Square;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class MoveServiceTest {

    private static final String WHITE =
            "white-player";

    private static final String BLACK =
            "black-player";

    private GameSession game;

    @BeforeEach
    void setUp() {

        game =
                new GameSession(
                        "test-channel",
                        WHITE,
                        BLACK
                );
    }

    @Test
    void shouldReleaseTheGameLockBeforeWaitingToSave() throws Exception {
        CountDownLatch moveApplied = new CountDownLatch(1);
        GameSession watchedGame = new GameSession("test-channel", WHITE, BLACK) {
            @Override
            public void addMove(String move) {
                super.addMove(move);
                moveApplied.countDown();
            }
        };

        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<MoveResult> move;
            synchronized (GameManager.getInstance()) {
                move = workers.submit(() -> MoveService.playMove(watchedGame, WHITE, "e4"));
                assertTrue(moveApplied.await(5, TimeUnit.SECONDS));
                var turn = workers.submit(watchedGame::getSideToMove);
                assertEquals(Side.BLACK, turn.get(5, TimeUnit.SECONDS));
                assertFalse(move.isDone(), "The move should still be waiting to save");
            }
            assertTrue(move.get(5, TimeUnit.SECONDS).success());
        }
    }

    @Test
    void shouldPlayCastlingWithCheck() {
        game.getBoard().loadFromFen("5k2/8/8/8/8/8/8/4K2R w K - 0 1");

        MoveResult result = MoveService.playMove(game, WHITE, "O-O+");

        assertTrue(result.success(), result.message());
        assertEquals(Piece.WHITE_KING, game.getBoard().getPiece(Square.G1));
        assertTrue(game.getBoard().isKingAttacked());
    }

    // ==========================================================
    // NORMAL LEGAL MOVE
    // ==========================================================

    @Test
    void shouldPlayLegalMove() {

        MoveResult result =
                MoveService.playMove(
                        game,
                        WHITE,
                        "e4"
                );

        assertTrue(
                result.success()
        );

        assertEquals(
                1,
                game.getMoveHistory()
                        .size()
        );

        assertEquals(
                "e4",
                game.getMoveHistory()
                        .getFirst()
        );

        assertEquals(
                Side.BLACK,
                game.getSideToMove()
        );

        assertTrue(
                game.isActive()
        );
    }

    // ==========================================================
    // WRONG TURN
    // ==========================================================

    @Test
    void shouldRejectWrongTurn() {

        assertTrue(
                MoveService.playMove(
                        game,
                        WHITE,
                        "e4"
                ).success()
        );

        MoveResult result =
                MoveService.playMove(
                        game,
                        WHITE,
                        "Nf3"
                );

        assertFalse(
                result.success()
        );

        assertTrue(
                result.message()
                        .toLowerCase()
                        .contains(
                                "not your turn"
                        )
        );

        assertEquals(
                1,
                game.getMoveHistory()
                        .size()
        );
    }

    // ==========================================================
    // ILLEGAL MOVE
    // ==========================================================

    @Test
    void shouldRejectIllegalMove() {

        MoveResult result =
                MoveService.playMove(
                        game,
                        WHITE,
                        "e5"
                );

        assertFalse(
                result.success()
        );

        assertTrue(
                game.getMoveHistory()
                        .isEmpty()
        );

        assertEquals(
                Side.WHITE,
                game.getSideToMove()
        );
    }

    // ==========================================================
    // CHECKMATE
    // Fool's Mate
    // ==========================================================

    @Test
    void shouldDetectCheckmate() {

        assertSuccess(
                WHITE,
                "f3"
        );

        assertSuccess(
                BLACK,
                "e5"
        );

        assertSuccess(
                WHITE,
                "g4"
        );

        MoveResult mate =
                MoveService.playMove(
                        game,
                        BLACK,
                        "Qh4#"
                );

        assertTrue(
                mate.success()
        );

        assertFalse(
                game.isActive()
        );

        assertEquals(
                "Checkmate",
                game.getEndReason()
        );

        assertEquals(
                0,
                game.getWhiteScore()
        );

        assertEquals(
                1,
                game.getBlackScore()
        );

        assertTrue(
                mate.message()
                        .contains(
                                "CHECKMATE"
                        )
        );
    }

    // ==========================================================
    // STALEMATE
    // ==========================================================

    @Test
    void shouldDetectStalemate() {

        /*
         * Before:
         *
         * Black king: a8
         * White queen: b6
         * White king: c6
         *
         * Qc7 produces stalemate.
         */
        game.getBoard()
                .loadFromFen(
                        "k7/8/1QK5/8/8/8/8/8 w - - 0 1"
                );

        MoveResult result =
                MoveService.playMove(
                        game,
                        WHITE,
                        "Qc7"
                );

        assertTrue(
                result.success()
        );

        assertFalse(
                game.isActive()
        );

        assertEquals(
                "Stalemate",
                game.getEndReason()
        );

        assertEquals(
                0.5,
                game.getWhiteScore()
        );

        assertEquals(
                0.5,
                game.getBlackScore()
        );
    }

    // ==========================================================
    // THREEFOLD REPETITION
    // ==========================================================

    @Test
    void shouldDetectThreefoldRepetition() {

        assertSuccess(
                WHITE,
                "Nf3"
        );

        assertSuccess(
                BLACK,
                "Nf6"
        );

        assertSuccess(
                WHITE,
                "Ng1"
        );

        assertSuccess(
                BLACK,
                "Ng8"
        );

        assertSuccess(
                WHITE,
                "Nf3"
        );

        assertSuccess(
                BLACK,
                "Nf6"
        );

        assertSuccess(
                WHITE,
                "Ng1"
        );

        MoveResult result =
                MoveService.playMove(
                        game,
                        BLACK,
                        "Ng8"
                );

        assertTrue(
                result.success()
        );

        assertFalse(
                game.isActive()
        );

        assertEquals(
                "Threefold Repetition",
                game.getEndReason()
        );

        assertEquals(
                0.5,
                game.getWhiteScore()
        );

        assertEquals(
                0.5,
                game.getBlackScore()
        );
    }

    // ==========================================================
    // 50-MOVE RULE
    // ==========================================================

    @Test
    void shouldDetectFiftyMoveRule() {

        /*
         * Half-move counter is already 99.
         *
         * Rb2 is:
         * - not a pawn move
         * - not a capture
         *
         * therefore counter becomes 100.
         */
        game.getBoard()
                .loadFromFen(
                        "7k/8/8/8/8/8/8/KR6 w - - 99 50"
                );

        MoveResult result =
                MoveService.playMove(
                        game,
                        WHITE,
                        "Rb2"
                );

        assertTrue(
                result.success()
        );

        assertFalse(
                game.isActive()
        );

        assertEquals(
                "50-Move Rule",
                game.getEndReason()
        );
    }

    // ==========================================================
    // INSUFFICIENT MATERIAL
    // ==========================================================

    @Test
    void shouldDetectInsufficientMaterial() {

        /*
         * King + Bishop vs King
         */
        game.getBoard()
                .loadFromFen(
                        "7k/8/8/8/8/8/2B5/K7 w - - 0 1"
                );

        MoveResult result =
                MoveService.playMove(
                        game,
                        WHITE,
                        "Bf5"
                );

        assertTrue(
                result.success()
        );

        assertFalse(
                game.isActive()
        );

        assertEquals(
                "Insufficient Material",
                game.getEndReason()
        );
    }

    // ==========================================================
    // CASTLING
    // ==========================================================

    @Test
    void shouldSupportCastling() {

        assertSuccess(
                WHITE,
                "e4"
        );

        assertSuccess(
                BLACK,
                "e5"
        );

        assertSuccess(
                WHITE,
                "Nf3"
        );

        assertSuccess(
                BLACK,
                "Nc6"
        );

        assertSuccess(
                WHITE,
                "Bc4"
        );

        assertSuccess(
                BLACK,
                "Bc5"
        );

        MoveResult result =
                MoveService.playMove(
                        game,
                        WHITE,
                        "O-O"
                );

        assertTrue(
                result.success()
        );

        assertEquals(
                Piece.WHITE_KING,
                game.getBoard()
                        .getPiece(
                                Square.G1
                        )
        );

        assertEquals(
                Piece.WHITE_ROOK,
                game.getBoard()
                        .getPiece(
                                Square.F1
                        )
        );
    }

    // ==========================================================
    // EN PASSANT
    // ==========================================================

    @Test
    void shouldSupportEnPassant() {

        assertSuccess(
                WHITE,
                "e4"
        );

        assertSuccess(
                BLACK,
                "a6"
        );

        assertSuccess(
                WHITE,
                "e5"
        );

        assertSuccess(
                BLACK,
                "d5"
        );

        MoveResult result =
                MoveService.playMove(
                        game,
                        WHITE,
                        "exd6"
                );

        assertTrue(
                result.success()
        );

        assertEquals(
                Piece.WHITE_PAWN,
                game.getBoard()
                        .getPiece(
                                Square.D6
                        )
        );

        assertEquals(
                Piece.NONE,
                game.getBoard()
                        .getPiece(
                                Square.D5
                        )
        );
    }

    // ==========================================================
    // PROMOTION
    // ==========================================================

    @Test
    void shouldSupportPromotion() {

        game.getBoard()
                .loadFromFen(
                        "7k/4P3/8/8/8/8/8/K7 w - - 0 1"
                );

        MoveResult result =
                MoveService.playMove(
                        game,
                        WHITE,
                        "e8=q+"
                );

        assertTrue(
                result.success()
        );

        assertEquals(
                Piece.WHITE_QUEEN,
                game.getBoard()
                        .getPiece(
                                Square.E8
                        )
        );

        assertEquals(
                "e8=Q+",
                game.getMoveHistory()
                        .getFirst()
        );
    }

    // ==========================================================
    // HELPER
    // ==========================================================

    private void assertSuccess(
            String playerId,
            String san
    ) {

        MoveResult result =
                MoveService.playMove(
                        game,
                        playerId,
                        san
                );

        assertTrue(
                result.success(),
                () ->
                        "Move "
                                + san
                                + " failed: "
                                + result.message()
        );
    }
}
