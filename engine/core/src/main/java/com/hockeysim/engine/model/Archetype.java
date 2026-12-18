package com.hockeysim.engine.model;

import java.util.Map;

public enum Archetype {
    DYNAMIC_PLAYMAKER(PlayerGroup.FORWARD, "Dynamic Playmaker", "dynamic_playmaker"),
    CEREBRAL_PLAYMAKER(PlayerGroup.FORWARD, "Cerebral Playmaker", "cerebral_playmaker"),
    SNIPER(PlayerGroup.FORWARD, "Sniper", "sniper"),
    POWER_FORWARD(PlayerGroup.FORWARD, "Power Forward", "power_forward"),
    ELITE_TWO_WAY(PlayerGroup.FORWARD, "Elite Two-Way", "elite_two_way"),
    MATCHUP_FORWARD(PlayerGroup.FORWARD, "Matchup Forward", "matchup_forward"),
    NET_FRONT_GRINDER(PlayerGroup.FORWARD, "Net-Front Grinder", "net_front_grinder"),
    GRINDER(PlayerGroup.FORWARD, "Grinder", "grinder"),
    SPEED_CHECKER(PlayerGroup.FORWARD, "Speed Checker", "speed_checker"),
    AGITATOR(PlayerGroup.FORWARD, "Agitator", "agitator"),
    ENFORCER(PlayerGroup.FORWARD, "Enforcer", "enforcer"),

    OFFENSIVE_ROVER(PlayerGroup.DEFENSE, "Offensive Rover", "offensive_rover"),
    PUCK_MOVER(PlayerGroup.DEFENSE, "Puck-Mover", "puck_mover"),
    POINT_SHOOTER(PlayerGroup.DEFENSE, "Point Shooter", "point_shooter"),
    TWO_WAY_D(PlayerGroup.DEFENSE, "Two-Way D", "two_way_d"),
    SHUTDOWN_D(PlayerGroup.DEFENSE, "Shutdown D", "shutdown_d"),
    PHYSICAL_STAY_AT_HOME(PlayerGroup.DEFENSE, "Physical Stay-at-Home", "physical_stay_at_home"),

    POSITIONAL(PlayerGroup.GOALIE, "Positional", "positional"),
    ATHLETIC(PlayerGroup.GOALIE, "Athletic", "athletic"),
    HYBRID(PlayerGroup.GOALIE, "Hybrid", "hybrid");

    private final PlayerGroup group;
    private final String label;
    private final String shapeNameKey;

    Archetype(PlayerGroup group, String label, String shapeNameKey) {
        this.group = group;
        this.label = label;
        this.shapeNameKey = shapeNameKey;
    }

    public PlayerGroup group() { return group; }

    public String label() { return label; }

    public String shapeKey() {
        String prefix = switch (group) {
            case FORWARD -> "forward";
            case DEFENSE -> "defense";
            case GOALIE -> "goalie";
        };
        return prefix + "." + shapeNameKey;
    }

    private static final Map<String, Archetype> BY_LABEL;
    static {
        Map<String, Archetype> byLabel = new java.util.LinkedHashMap<>();
        for (Archetype a : values()) {
            byLabel.put(a.label, a);
        }
        BY_LABEL = Map.copyOf(byLabel);
    }

    public static Archetype fromLabel(String label) {
        Archetype a = BY_LABEL.get(label);
        if (a == null) {
            throw new IllegalArgumentException("Unknown archetype label: " + label);
        }
        return a;
    }
}
