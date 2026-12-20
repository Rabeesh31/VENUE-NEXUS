package com.venuenexus.settings.entity;

/**
 * Order cutoff rule controlling when an order becomes immutable.
 */
public enum OrderCutoffRule {
    UNTIL_ACCEPTED,
    UNTIL_PREPARING,
    NONE
}
