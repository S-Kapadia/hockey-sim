package com.hockeysim.engine.model;

import java.time.LocalDate;

public record PlayerIdentity(
        String firstName, String lastName, String nationality, LocalDate birthDate,
        String birthplaceCity, String birthplaceRegion,
        int heightCm, int weightKg, Handedness handedness,
        Position primaryPosition, Position secondaryPosition, double secondaryPositionFamiliarity,
        int preferredJerseyNumber) {

    public PlayerIdentity {
        if (secondaryPosition == null && secondaryPositionFamiliarity != 0.0) {
            throw new IllegalArgumentException("secondaryPositionFamiliarity must be 0 when there is no secondary position");
        }
    }
}
