package com.hockeysim.api;

public final class GameNotCompleteException extends RuntimeException {
    public GameNotCompleteException(long gameId) {
        super("Game " + gameId + " has not been played yet.");
    }
}
