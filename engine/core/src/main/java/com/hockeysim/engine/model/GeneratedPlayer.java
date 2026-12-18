package com.hockeysim.engine.model;

import com.hockeysim.engine.generate.DraftInfoGenerator;

public record GeneratedPlayer(
        PlayerIdentity identity, RatingsSnapshot ratings, ArchetypeBlend archetypeBlend, Traits traits,
        SkaterTendencies skaterTendencies, GoalieTendencies goalieTendencies, Ceilings ceilings,
        DraftInfoGenerator.DraftInfo draftInfo, int ovr) {}
