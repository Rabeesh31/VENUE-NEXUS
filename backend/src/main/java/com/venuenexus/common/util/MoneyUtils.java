package com.venuenexus.common.util;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Exact monetary conversion utilities avoiding floating-point arithmetic.
 * Persisted values use minor units (paise, integer BIGINT); domain conversions
 * use {@link BigDecimal} with scale 2.
 */
public final class MoneyUtils {

    private static final int CURRENCY_SCALE = 2;

    private MoneyUtils() {
    }

    /**
     * Converts integer minor units (paise) to exact major-unit {@link BigDecimal} (e.g. 48000 -> 480.00).
     */
    public static BigDecimal paiseToBigDecimal(long paise) {
        if (paise < 0) {
            throw new IllegalArgumentException("Monetary amount must not be negative");
        }
        return BigDecimal.valueOf(paise, CURRENCY_SCALE);
    }

    /**
     * Converts a non-negative {@link BigDecimal} major-unit amount to exact minor units (paise).
     */
    public static long bigDecimalToPaise(BigDecimal amount) {
        if (amount == null) {
            throw new IllegalArgumentException("Monetary amount must not be null");
        }
        if (amount.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Monetary amount must not be negative");
        }
        BigDecimal scaled = amount.setScale(CURRENCY_SCALE, RoundingMode.UNNECESSARY);
        return scaled.movePointRight(CURRENCY_SCALE).longValueExact();
    }

    /**
     * Computes exact line total in paise without overflow or floating-point rounding.
     */
    public static long multiplyPaise(long unitPricePaise, int quantity) {
        if (unitPricePaise < 0) {
            throw new IllegalArgumentException("Unit price must not be negative");
        }
        if (quantity <= 0) {
            throw new IllegalArgumentException("Quantity must be greater than zero");
        }
        return Math.multiplyExact(unitPricePaise, quantity);
    }
}
