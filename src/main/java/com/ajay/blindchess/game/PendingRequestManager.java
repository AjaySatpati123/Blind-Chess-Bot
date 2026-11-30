package com.ajay.blindchess.game;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class PendingRequestManager {

    public enum RequestType {
        DRAW,
        CANCEL
    }

    public record PendingRequest(
            String requestId,
            String gameId,
            RequestType type,
            String requesterId,
            String opponentId
    ) {
    }

    private record RequestKey(
            String gameId,
            RequestType type
    ) {
    }

    private static final Map<RequestKey, PendingRequest>
            PENDING_REQUESTS =
            new ConcurrentHashMap<>();

    private PendingRequestManager() {
    }

    // ==========================================================
    // CREATE REQUEST
    // ==========================================================

    public static PendingRequest createIfAbsent(
            String gameId,
            RequestType type,
            String requesterId,
            String opponentId
    ) {

        RequestKey key =
                new RequestKey(
                        gameId,
                        type
                );

        PendingRequest request =
                new PendingRequest(
                        UUID.randomUUID().toString(),
                        gameId,
                        type,
                        requesterId,
                        opponentId
                );

        PendingRequest existing =
                PENDING_REQUESTS.putIfAbsent(
                        key,
                        request
                );

        if (existing != null) {
            return null;
        }

        return request;
    }

    // ==========================================================
    // GET
    // ==========================================================

    public static PendingRequest get(
            String gameId,
            RequestType type
    ) {

        return PENDING_REQUESTS.get(
                new RequestKey(
                        gameId,
                        type
                )
        );
    }

    // ==========================================================
    // CONSUME REQUEST
    // ==========================================================

    /*
     * Removes the pending request only if the requestId matches.
     *
     * This makes old Discord buttons invalid.
     */
    public static PendingRequest consume(
            String gameId,
            RequestType type,
            String requestId
    ) {

        RequestKey key =
                new RequestKey(
                        gameId,
                        type
                );

        PendingRequest current =
                PENDING_REQUESTS.get(key);

        if (current == null) {
            return null;
        }

        if (!current.requestId()
                .equals(requestId)) {

            return null;
        }

        boolean removed =
                PENDING_REQUESTS.remove(
                        key,
                        current
                );

        return removed
                ? current
                : null;
    }

    // ==========================================================
    // CLEAR SPECIFIC REQUEST
    // ==========================================================

    public static void clear(
            String gameId,
            RequestType type,
            String requestId
    ) {

        RequestKey key =
                new RequestKey(
                        gameId,
                        type
                );

        PendingRequest current =
                PENDING_REQUESTS.get(key);

        if (current == null) {
            return;
        }

        if (!current.requestId()
                .equals(requestId)) {

            return;
        }

        PENDING_REQUESTS.remove(
                key,
                current
        );
    }

    // ==========================================================
    // CLEAR EVERYTHING FOR FINISHED GAME
    // ==========================================================

    public static void clearForGame(
            String gameId
    ) {

        PENDING_REQUESTS.keySet()
                .removeIf(
                        key ->
                                key.gameId()
                                        .equals(gameId)
                );
    }
}