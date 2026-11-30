package com.ajay.blindchess.game;

import com.ajay.blindchess.game.PendingRequestManager.PendingRequest;
import com.ajay.blindchess.game.PendingRequestManager.RequestType;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PendingRequestManagerTest {

    private String gameId;

    @BeforeEach
    void setUp() {

        gameId =
                UUID.randomUUID()
                        .toString();
    }

    @AfterEach
    void cleanUp() {

        PendingRequestManager.clearForGame(
                gameId
        );
    }

    @Test
    void shouldCreateRequest() {

        PendingRequest request =
                PendingRequestManager.createIfAbsent(
                        gameId,
                        RequestType.DRAW,
                        "player1",
                        "player2"
                );

        assertNotNull(
                request
        );

        assertEquals(
                gameId,
                request.gameId()
        );
    }

    @Test
    void shouldRejectDuplicateDrawRequest() {

        PendingRequest first =
                PendingRequestManager.createIfAbsent(
                        gameId,
                        RequestType.DRAW,
                        "player1",
                        "player2"
                );

        PendingRequest second =
                PendingRequestManager.createIfAbsent(
                        gameId,
                        RequestType.DRAW,
                        "player1",
                        "player2"
                );

        assertNotNull(
                first
        );

        assertNull(
                second
        );
    }

    @Test
    void drawAndCancelCanExistIndependently() {

        PendingRequest draw =
                PendingRequestManager.createIfAbsent(
                        gameId,
                        RequestType.DRAW,
                        "player1",
                        "player2"
                );

        PendingRequest cancel =
                PendingRequestManager.createIfAbsent(
                        gameId,
                        RequestType.CANCEL,
                        "player1",
                        "player2"
                );

        assertNotNull(
                draw
        );

        assertNotNull(
                cancel
        );
    }

    @Test
    void staleRequestIdMustNotConsumeNewRequest() {

        PendingRequest request =
                PendingRequestManager.createIfAbsent(
                        gameId,
                        RequestType.DRAW,
                        "player1",
                        "player2"
                );

        PendingRequest consumed =
                PendingRequestManager.consume(
                        gameId,
                        RequestType.DRAW,
                        "wrong-request-id"
                );

        assertNull(
                consumed
        );

        assertNotNull(
                PendingRequestManager.get(
                        gameId,
                        RequestType.DRAW
                )
        );

        PendingRequest correct =
                PendingRequestManager.consume(
                        gameId,
                        RequestType.DRAW,
                        request.requestId()
                );

        assertNotNull(
                correct
        );

        assertNull(
                PendingRequestManager.get(
                        gameId,
                        RequestType.DRAW
                )
        );
    }
}