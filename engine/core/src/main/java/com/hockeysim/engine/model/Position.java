package com.hockeysim.engine.model;

public enum Position {
    C, LW, RW, D, G;

    public static Position normalize(String raw) {
        return switch (raw) {
            case "C" -> C;
            case "L", "LW" -> LW;
            case "R", "RW" -> RW;
            case "D" -> D;
            case "G" -> G;
            default -> throw new IllegalArgumentException("Unknown position code: " + raw);
        };
    }

    public PlayerGroup group() {
        return switch (this) {
            case C, LW, RW -> PlayerGroup.FORWARD;
            case D -> PlayerGroup.DEFENSE;
            case G -> PlayerGroup.GOALIE;
        };
    }
}
