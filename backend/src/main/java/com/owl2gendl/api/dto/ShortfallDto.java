package com.owl2gendl.api.dto;

/** A construct for which fewer axioms were generated than requested. */
public record ShortfallDto(String constructId, String displayName, int requested, int generated) {
}
