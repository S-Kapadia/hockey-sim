package com.hockeysim.engine.storage;

import java.time.LocalDate;

public record PlayerProfileRecord(
        long playerId,
        String firstName,
        String lastName,
        String nationality,
        LocalDate birthDate,
        String birthplaceCity,
        String birthplaceRegion,
        int heightCm,
        int weightKg,
        String handedness,
        String primaryPosition,
        String secondaryPosition,
        int jerseyNumber,
        Integer ovr,
        String dominantArchetype,
        double dominantWeight,
        String secondaryArchetype,
        double secondaryWeight) {}
