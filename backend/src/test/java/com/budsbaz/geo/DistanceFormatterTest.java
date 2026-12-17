package com.budsbaz.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class DistanceFormatterTest {

    @Test
    void neverShowsLessThanHalfAKilometre() {
        assertThat(DistanceFormatter.format(0).km()).isEqualTo(0.5);
        assertThat(DistanceFormatter.format(120).km()).isEqualTo(0.5);
    }

    @Test
    void roundsToNearestHalfKilometre() {
        assertThat(DistanceFormatter.format(1_240).km()).isEqualTo(1.0);
        assertThat(DistanceFormatter.format(1_260).km()).isEqualTo(1.5);
        assertThat(DistanceFormatter.format(3_200).km()).isEqualTo(3.0);
    }

    @Test
    void minutesComeFromTheRoundedDistance() {
        // 1.0 km at 18 km/h = 3.33 min -> 4; 1,240 m and 1,010 m both round to 1.0 km.
        assertThat(DistanceFormatter.format(1_240).minutes()).isEqualTo(4);
        assertThat(DistanceFormatter.format(1_010).minutes()).isEqualTo(4);
        // 3.0 km -> exactly 10 min.
        assertThat(DistanceFormatter.format(3_200).minutes()).isEqualTo(10);
    }

    @Test
    void rejectsNegativeOrMissingDistances() {
        assertThatThrownBy(() -> DistanceFormatter.format(-1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DistanceFormatter.format(Double.NaN)).isInstanceOf(IllegalArgumentException.class);
    }
}
