package com.hockeysim.engine.model;

public record SkaterRatings(
        int topSpeed, int acceleration, int agility, int balance, int stamina,
        int stickhandling, int puckProtection, int handEye,
        int passingAccuracy, int vision,
        int wristShotAccuracy, int release, int slapShotPower, int slapShotAccuracy,
        int offensiveAwareness, int defensivePositioning, int poise,
        int stickChecking, int shotBlocking, int gapControl,
        int strength, int bodyChecking, int fighting,
        int faceoffs) implements RatingsSnapshot {

    public SkaterRatings {
        topSpeed = clamp(topSpeed);
        acceleration = clamp(acceleration);
        agility = clamp(agility);
        balance = clamp(balance);
        stamina = clamp(stamina);
        stickhandling = clamp(stickhandling);
        puckProtection = clamp(puckProtection);
        handEye = clamp(handEye);
        passingAccuracy = clamp(passingAccuracy);
        vision = clamp(vision);
        wristShotAccuracy = clamp(wristShotAccuracy);
        release = clamp(release);
        slapShotPower = clamp(slapShotPower);
        slapShotAccuracy = clamp(slapShotAccuracy);
        offensiveAwareness = clamp(offensiveAwareness);
        defensivePositioning = clamp(defensivePositioning);
        poise = clamp(poise);
        stickChecking = clamp(stickChecking);
        shotBlocking = clamp(shotBlocking);
        gapControl = clamp(gapControl);
        strength = clamp(strength);
        bodyChecking = clamp(bodyChecking);
        fighting = clamp(fighting);
        faceoffs = clamp(faceoffs);
    }

    private static int clamp(int v) { return Math.max(0, Math.min(100, v)); }
}
