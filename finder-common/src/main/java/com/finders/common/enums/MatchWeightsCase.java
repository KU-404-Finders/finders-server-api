package com.finders.common.enums;

/** Which comparable features contributed to the score; scores are similarities, not probabilities. */
public enum MatchWeightsCase {
    LOCATION_TEXT_IMAGE,
    LOCATION_IMAGE,
    LOCATION_TEXT,
    LOCATION_ONLY
}
