package com.budsbaz.geo;

/**
 * Turns an exact distance into what other users may see: kilometres rounded to the nearest 0.5 km
 * (never below 0.5) and an estimated travel time in minutes based on the rounded distance,
 * so neither value leaks a more precise location.
 */
public final class DistanceFormatter {

    static final double ROUNDING_KM = 0.5;

    /** TODO-VERIFY: rough average city speed; tune against real Bengaluru travel times. */
    static final double AVERAGE_CITY_SPEED_KMH = 18.0;

    private DistanceFormatter() {
    }

    public static PublicDistance format(double exactMetres) {
        if (Double.isNaN(exactMetres) || exactMetres < 0) {
            throw new IllegalArgumentException("Distance must be a non-negative number of metres");
        }
        double km = exactMetres / 1000.0;
        double roundedKm = Math.max(ROUNDING_KM, Math.round(km / ROUNDING_KM) * ROUNDING_KM);
        // Multiply before dividing so whole results (e.g. 3.0 km -> 10 min) stay exact in floating point.
        int minutes = (int) Math.max(1, Math.ceil(roundedKm * 60 / AVERAGE_CITY_SPEED_KMH));
        return new PublicDistance(roundedKm, minutes);
    }

    /** A distance safe to show other users. */
    public record PublicDistance(double km, int minutes) {
    }
}
