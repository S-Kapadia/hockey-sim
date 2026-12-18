package com.hockeysim.engine.model;

// A player's archetype can be a blend of a dominant archetype and (optionally)
// a secondary one. `secondary` is nullable -- no secondary archetype when a
// player is a "pure" archetype, in which case `secondaryWeight` is 0.0.
public record ArchetypeBlend(Archetype dominant, double dominantWeight, Archetype secondary, double secondaryWeight) {}
