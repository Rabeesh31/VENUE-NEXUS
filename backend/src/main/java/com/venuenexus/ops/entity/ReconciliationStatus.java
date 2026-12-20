package com.venuenexus.ops.entity;

/**
 * Daily payment reconciliation run status.
 */
public enum ReconciliationStatus {
    RUNNING,
    OK,
    MISMATCH,
    FAILED
}
