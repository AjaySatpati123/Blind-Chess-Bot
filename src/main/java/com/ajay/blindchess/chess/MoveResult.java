package com.ajay.blindchess.chess;

public record MoveResult(
        boolean success,
        boolean gameFinished,
        String message
) {
    public MoveResult(boolean success, String message) {
        this(success, false, message);
    }
}
